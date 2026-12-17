#!/usr/bin/env bash
# 端到端测试：三条跨端链路（观众解锁、后台建内容到观众端、能力位差异）
#
#   ./scripts/e2e.sh              # 服务没起就先起（只灌元数据，不转码），跑完保留服务
#   ./scripts/e2e.sh --stop       # 跑完停掉本脚本拉起的服务
#   ./scripts/e2e.sh --headed     # 有头跑，方便看每一步
#   ./scripts/e2e.sh --ui         # 打开 Playwright UI 单步调试
#   ./scripts/e2e.sh viewer       # 只跑某个 spec：viewer / admin / capability
#
# 前置：Docker 在跑（MySQL/Redis/RustFS）。没起就由本脚本调 dev.sh 拉起，约 40 秒。
# 为什么不用 Playwright 自带的 webServer：它只能托管单进程，托管不了 compose 与后端，
# 拉起逻辑统一交给 dev.sh，这里只负责「认端口 + 必要时拉起 + 跑 + 收尾」。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
API="${YC_API_URL:-http://localhost:8080}"

STOP=0
ARGS=()
SPEC=""
for arg in "$@"; do
  case "$arg" in
    --stop) STOP=1 ;;
    --headed) ARGS+=(--headed) ;;
    --ui) ARGS+=(--ui) ;;
    viewer) SPEC="tests/viewer.spec.ts" ;;
    admin) SPEC="tests/admin-to-h5.spec.ts" ;;
    capability) SPEC="tests/capability.spec.ts" ;;
    *) echo "未知参数：$arg"; exit 2 ;;
  esac
done

green() { printf '\033[32m%s\033[0m\n' "$1"; }
red() { printf '\033[31m%s\033[0m\n' "$1"; }
yellow() { printf '\033[33m%s\033[0m\n' "$1"; }

up() { curl -sf -m 2 -o /dev/null "$1"; }

# 端口是漂的：5173 常被别的项目（yichen-erp、yichen-mall）占着，vite 会自己往后跳。
# 与其让人手工 export，不如按页面标题认人——认到哪个端口用哪个。
detect_port() { # detect_port <起始端口> <标题精确文本>
  local p
  for p in $(seq "$1" $(($1 + 12))); do
    if curl -sf -m 1 "http://localhost:$p/" 2>/dev/null | grep -q ">$2<"; then
      echo "$p"
      return 0
    fi
  done
  return 1
}

load_ports() {
  local p
  if [ -n "${YC_H5_URL:-}" ]; then
    H5="$YC_H5_URL"
  elif p="$(detect_port 5173 "易宸短剧")"; then
    H5="http://localhost:$p"
    export YC_H5_URL="$H5"
  fi
  if [ -n "${YC_ADMIN_URL:-}" ]; then
    ADMIN="$YC_ADMIN_URL"
  elif p="$(detect_port 5173 "易宸短剧管理后台")"; then
    ADMIN="http://localhost:$p"
    export YC_ADMIN_URL="$ADMIN"
  fi
}

STARTED=0
load_ports
if ! up "$API/actuator/health" || [ -z "${H5:-}" ] || [ -z "${ADMIN:-}" ]; then
  yellow "服务没全起（API / H5 / 后台 至少一个不通），调 dev.sh --meta-only 拉起"
  "$ROOT/scripts/dev.sh" --meta-only || { red "dev.sh 启动失败，看 .logs/"; exit 1; }
  STARTED=1
  unset H5 ADMIN
  load_ports
fi

if [ -z "${H5:-}" ] || [ -z "${ADMIN:-}" ]; then
  red "认不出前端端口（按页面标题找 5173–5185 没找到）。手工指定：YC_H5_URL=... YC_ADMIN_URL=... ./scripts/e2e.sh"
  exit 1
fi
if ! up "$API/actuator/health"; then
  red "后端未就绪：$API/actuator/health"
  exit 1
fi

yellow "API=$API H5=$H5 ADMIN=$ADMIN"

# 第一件删 Redis 里的频控键；第二件回滚这个号的解锁：删解锁记录、删对应流水，
# 余额与累计额一律**按剩余流水重算**（口径就是 WalletService 的 balance = SUM(amount)），
# 不用「加回多少」那种增量写法——增量一旦和库里历史对不上，就会越修越偏。
# 手机号在库里是 HMAC 摘要（PhoneCrypto），这里按同一 key 算摘要来定位，不碰明文。
reset_viewer_state() {
  local phone="${YC_E2E_VIEWER_PHONE:-19900000001}"

  if docker ps --format '{{.Names}}' 2>/dev/null | grep -qx yc-redis; then
    local keys
    keys="$(docker exec yc-redis redis-cli --scan --pattern "yc:v1:sms:*:${phone}*" 2>/dev/null | tr -d '\r')"
    if [ -n "$keys" ]; then
      echo "$keys" | xargs docker exec -i yc-redis redis-cli DEL >/dev/null 2>&1 || true
    fi
  else
    yellow "没找到 yc-redis，跳过短信频控清理（连跑可能撞「操作太频繁」）"
  fi

  if ! docker ps --format '{{.Names}}' 2>/dev/null | grep -qx yc-mysql; then
    yellow "没找到 yc-mysql，跳过解锁记录回滚（付费集用完时用例会自己报错并说明怎么清）"
    return 0
  fi

  local env_file="$ROOT/deploy/.env"
  [ -f "$env_file" ] || env_file="$ROOT/deploy/.env.example"
  local hmac pwd hash
  hmac="$(sed -n 's/^YC_PHONE_HMAC_KEY=\([^ ]*\).*/\1/p' "$env_file" | head -1)"
  pwd="$(sed -n 's/^MYSQL_ROOT_PASSWORD=\([^ ]*\).*/\1/p' "$env_file" | head -1)"
  if [ -z "$hmac" ] || [ -z "$pwd" ]; then
    yellow "读不到 YC_PHONE_HMAC_KEY / MYSQL_ROOT_PASSWORD，跳过解锁记录回滚"
    return 0
  fi
  hash="$(printf '%s' "$phone" | openssl dgst -sha256 -hmac "$hmac" -r | cut -d' ' -f1)"

  docker exec yc-mysql mysql -uroot -p"$pwd" yichen_drama -e "
    set @uid = (select id from app_user where phone_hash = '${hash}' limit 1);
    delete from coin_flow where uid = @uid and biz_type = 'EPISODE_UNLOCK';
    delete from unlock_record where uid = @uid;
    update coin_account
       set balance      = (select coalesce(sum(amount), 0) from coin_flow f where f.uid = @uid),
           total_earned = (select coalesce(sum(amount), 0) from coin_flow f where f.uid = @uid and f.amount > 0),
           total_spent  = (select coalesce(-sum(amount), 0) from coin_flow f where f.uid = @uid and f.amount < 0)
     where uid = @uid;
  " >/dev/null 2>&1 || yellow "解锁记录回滚失败（不影响首次运行）"
}
reset_viewer_state

# 转码是异步的：dev.sh 灌完演示数据就把转码任务投出去了，什么时候转完取决于机器。
# 播放接口对未转码的集直接回 409「视频处理中」，链路 A 会连锁定卡片都走不到——
# CI 上第一次跑就是这么红的。观众端接口要登录，脚本里不方便走完整登录流程，
# 所以改用后台的剧列表：`readyEpisodes` 涨到 2 就说明 9301 的第 1、2 集都转完了。
wait_episodes_ready() {
  local user="${YC_ADMIN_USER:-admin}" pass="${YC_ADMIN_PASSWORD:-yc-admin-dev-2026}"
  local token body ready i
  token="$(curl -s -X POST "$API/api/v1/admin/auth/login" -H 'Content-Type: application/json' \
    -d "{\"username\":\"${user}\",\"password\":\"${pass}\"}" \
    | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')"
  if [ -z "$token" ]; then
    yellow "拿不到后台 token，跳过转码等待（链路 A 可能因 409 失败）"
    return 0
  fi
  for i in $(seq 1 100); do
    body="$(curl -s -G "$API/api/v1/admin/dramas" --data-urlencode "keyword=隐婚总裁请签字" \
      -H "Authorization: Bearer ${token}" 2>/dev/null)"
    ready="$(printf '%s' "$body" | python3 -c '
import sys, json
try:
    rows = json.load(sys.stdin).get("data", {}).get("list", [])
except Exception:
    rows = []
print(next((r.get("readyEpisodes", 0) for r in rows if r.get("id") == 9301), 0))
' 2>/dev/null)"
    [ "${ready:-0}" -ge 2 ] && return 0
    [ "$i" = "1" ] && yellow "等演示片源转码（9301 已就绪 ${ready:-0}/2 集）…"
    sleep 3
  done
  red "等了 5 分钟，9301 只有 ${ready:-0} 集可播。先跑一次 ./scripts/dev.sh 让它转完再回来"
  return 1
}
wait_episodes_ready || exit 1

cd "$ROOT/e2e" || exit 1
if [ ! -d node_modules ]; then
  yellow "首次运行，安装 E2E 依赖与 Chromium（只装一次）"
  npm ci --silent || npm install --silent || { red "npm 安装失败"; exit 1; }
  npx playwright install chromium || { red "Chromium 下载失败"; exit 1; }
fi

RC=0
if [ -n "$SPEC" ]; then
  npx playwright test "$SPEC" "${ARGS[@]}" || RC=$?
else
  npx playwright test "${ARGS[@]}" || RC=$?
fi

if [ "$RC" -eq 0 ]; then
  green "E2E 全部通过"
else
  red "E2E 失败，报告：e2e/playwright-report/index.html；失败用例的 trace 在 e2e/test-results/"
fi

if [ "$STOP" -eq 1 ] && [ "$STARTED" -eq 1 ]; then
  yellow "停掉本脚本拉起的服务（容器保留）"
  "$ROOT/scripts/dev.sh" --stop
fi

exit "$RC"