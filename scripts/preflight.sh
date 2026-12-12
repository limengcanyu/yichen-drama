#!/usr/bin/env bash
# 上线前自检（P8-04）：对着部署机的 .env 逐项确认"生产该改的都改了"，再查库里有没有演示数据。
#   ./scripts/preflight.sh                    # 默认读 deploy/.env
#   ENV_FILE=/srv/yichen/.env ./scripts/preflight.sh
# 退出码 0 全部通过；1 有失败项（跳过项不算失败，但要看一眼）。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${ENV_FILE:-$ROOT/deploy/.env}"
DB="${MYSQL_DATABASE:-yichen_drama}"
CONTAINER="${MYSQL_CONTAINER:-yc-mysql}"
DB_USER="${MYSQL_ROOT_USER:-root}"
DB_PWD="${MYSQL_ROOT_PASSWORD:-root_pwd}"
DEMO_IDS="${DEMO_DRAMA_IDS:-9301,9302,9303,9304,9305,9306}"

PASS=0; FAIL=0; SKIP=0
ok()   { printf '\033[32m  ✓ %s\033[0m\n' "$1"; PASS=$((PASS + 1)); }
bad()  { printf '\033[31m  ✗ %s\033[0m\n' "$1"; FAIL=$((FAIL + 1)); }
skip() { printf '\033[33m  – %s\033[0m\n' "$1"; SKIP=$((SKIP + 1)); }

# 取配置值：先看环境变量，再读 .env；去掉行内注释与包裹引号
env_val() {
  local key="$1" v
  v="$(printenv "$key" 2>/dev/null || true)"
  if [[ -z "$v" && -f "$ENV_FILE" ]]; then
    v="$(grep -E "^${key}=" "$ENV_FILE" | tail -1 | cut -d= -f2-)"
    v="$(printf '%s' "$v" | sed -E 's/[[:space:]]+#.*$//')"
    v="$(printf '%s' "$v" | sed -E 's/^"(.*)"$/\1/; s/^'"'"'(.*)'"'"'$/\1/')"
  fi
  printf '%s' "$v"
}

# 必填且不得是占位值
need_secret() { # need_secret KEY 说明 [最小字节数]
  local key="$1" desc="$2" min="${3:-1}" v
  v="$(env_val "$key")"
  if [[ -z "$v" ]]; then
    bad "$key 未设置（${desc}）"
    return
  fi
  if [[ "$v" =~ (dev-only|change-me|placeholder|please) ]]; then
    bad "$key 还是占位值，必须换成随机串（${desc}）"
    return
  fi
  local bytes=${#v}
  if (( bytes < min )); then
    bad "$key 只有 ${bytes} 字节，至少 ${min} 字节（${desc}）"
    return
  fi
  ok "$key 已配置（${bytes} 字节）"
}

db_q() { # db_q "SQL"
  docker exec -i -e MYSQL_PWD="$DB_PWD" "$CONTAINER" \
    mysql -u"$DB_USER" -N -B --default-character-set=utf8mb4 "$DB" -e "$1" </dev/null 2>/dev/null
}

echo "== 配置文件 =="
if [[ -f "$ENV_FILE" ]]; then
  ok "读取 $ENV_FILE"
else
  bad "找不到 ${ENV_FILE}（上线前必须从 .env.example 复制并填好）"
fi

echo "== 密钥与开关 =="
need_secret YC_JWT_SECRET "登录令牌签名密钥" 32
need_secret YC_PLAY_SECRET "播放凭证密钥" 16
need_secret YC_PAY_CALLBACK_SECRET "支付回调验签密钥" 16
need_secret YC_PHONE_HMAC_KEY "手机号摘要密钥" 16
need_secret YC_ADMIN_PASSWORD "首个超管密码" 8
need_secret YC_METRICS_ADMIN_KEY "指标接口密钥" 8

aes="$(env_val YC_PHONE_AES_KEY)"
if [[ -z "$aes" ]]; then
  bad "YC_PHONE_AES_KEY 未设置（手机号密文密钥）"
elif [[ "$aes" == *dev-only* ]]; then
  bad "YC_PHONE_AES_KEY 还是仓库默认值"
else
  n="$(python3 -c 'import base64,sys
try: print(len(base64.b64decode(sys.argv[1], validate=True)))
except Exception: print(0)' "$aes")"
  if [[ "$n" == "32" ]]; then
    ok "YC_PHONE_AES_KEY 已配置（base64 32 字节）"
  else
    bad "YC_PHONE_AES_KEY 不是 base64 编码的 32 字节（当前解出 ${n} 字节）"
  fi
fi

sms_mock="$(env_val YC_SMS_MOCK)"
if [[ "$sms_mock" == "false" ]]; then
  ok "YC_SMS_MOCK=false（走真实短信网关）"
  [[ -z "$(env_val YC_SMS_URL)" ]] && bad "YC_SMS_MOCK=false 但 YC_SMS_URL 为空，服务会拒绝启动"
else
  bad "YC_SMS_MOCK 不是 false，线上无人能收到验证码"
fi

pay_mock="$(env_val YC_PAY_MOCK)"
if [[ "$pay_mock" == "false" ]]; then
  ok "YC_PAY_MOCK=false"
else
  bad "YC_PAY_MOCK 不是 false，充值会走 Mock 渠道"
fi

if [[ -n "$(env_val YC_ALERT_WEBHOOK)" ]]; then
  ok "YC_ALERT_WEBHOOK 已配置（告警会推送到 IM/邮箱）"
else
  skip "YC_ALERT_WEBHOOK 未配置：告警只写日志，靠日志平台抓 [alert]"
fi

echo "== 数据库 =="
if ! db_q "SELECT 1" >/dev/null 2>&1; then
  skip "连不上数据库（$CONTAINER / ${DB}）：演示数据与超管检查跳过，部署后补跑本脚本"
else
  left="$(echo "$DEMO_IDS" | tr ',' '\n' | while read -r id; do
            db_q "SELECT COUNT(*) FROM drama WHERE id=$id"
          done | awk '{s+=$1} END {print s+0}')"
  if [[ "$left" == "0" ]]; then
    ok "演示剧 9301–9306 已清空"
  else
    bad "库里还有 $left 部演示剧：先跑 ./scripts/purge_demo_data.sh --yes"
  fi

  admins="$(db_q "SELECT COUNT(*) FROM admin_user")"
  if [[ "${admins:-0}" -ge 1 ]]; then
    ok "后台超管已存在（$admins 个账号）"
  else
    bad "admin_user 为空：服务首次启动会用 YC_ADMIN_PASSWORD 建超管，确认密码已配好"
  fi
fi

echo "== 磁盘与备份 =="
if "$ROOT/scripts/disk_check.sh" >/dev/null 2>&1; then
  ok "磁盘水位与备份年龄正常（详情：./scripts/disk_check.sh）"
else
  bad "磁盘或备份检查未通过：手跑 ./scripts/disk_check.sh 看具体项"
fi

echo
printf '通过 %d 项，失败 %d 项，跳过 %d 项\n' "$PASS" "$FAIL" "$SKIP"
if (( FAIL > 0 )); then
  printf '\033[31m还有 %d 项没准备好，先别上线\033[0m\n' "$FAIL"
  exit 1
fi
printf '\033[32m自检通过。下一步：./scripts/smoke.sh（对生产域名）\033[0m\n'