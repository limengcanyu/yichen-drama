#!/usr/bin/env bash
# 演示媒体准备：给 seed_demo.sql 里的剧集生成样片，走「后台上传票据 → 直传对象存储 → 登记转码 → Worker 转码」的真实链路。
#
#   ./scripts/seed_media.sh                # 默认 6 部剧的每部前 2 集（跳过草稿剧 9303）
#   ./scripts/seed_media.sh 9301           # 只补 9301 的前 2 集
#   ./scripts/seed_media.sh 9301,9304 1    # 只补两部剧的第 1 集
#
# 前置：MySQL/Redis/RustFS 已起、后端 8080 在跑（transcode.enabled=true 且机器上有 ffmpeg）、已灌 seed_demo.sql。
# 为什么需要它：seed 只写元数据，不写对象存储里的视频，所以剧集初始状态是「待转码」；
# 不跑这一步，页面能打开但一点播放就提示「这一集还在转码」。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE="${YC_SEED_MEDIA_BASE:-http://localhost:8080}"
ADMIN_USER="${YC_ADMIN_USER:-admin}"
ADMIN_PWD="${YC_ADMIN_PASSWORD:-yc-admin-dev-2026}"
DRAMA_IDS="${1:-9301,9302,9304,9305,9306}"
EPISODE_NOS="${2:-1,2}"
WAIT_SECS="${YC_SEED_MEDIA_WAIT:-420}"

PASS=0
FAIL=0
green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }
die() { red "$1"; exit 2; }

command -v ffmpeg >/dev/null 2>&1 || die "找不到 ffmpeg，先安装：brew install ffmpeg"
command -v python3 >/dev/null 2>&1 || die "找不到 python3"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
SAMPLE="$TMP/sample.mp4"

# 8 秒样片：色条 + 正弦音，够验证播放链路，转码也快
ffmpeg -hide_banner -loglevel error -y \
  -f lavfi -i "testsrc=size=640x360:rate=25:duration=8" \
  -f lavfi -i "sine=frequency=440:duration=8" \
  -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest "$SAMPLE" \
  || die "生成样片失败"

TOKEN="$(curl -s -X POST "$BASE/api/v1/admin/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"$ADMIN_USER\",\"password\":\"$ADMIN_PWD\"}" \
  | python3 -c 'import sys,json;d=json.load(sys.stdin);print(d.get("data",{}).get("token",""))')"
[[ -n "$TOKEN" ]] || die "后台登录失败，检查 $ADMIN_USER / 密码与后端是否在跑"

json_get() { # json_get <json> <python 表达式，d 为根对象>
  python3 -c "import sys,json;d=json.loads(sys.argv[1]);print($2)" "$1"
}

probe="$(curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/v1/admin/dramas/9301")"
[[ "$(json_get "$probe" 'd.get("code")')" == "0" ]] || die "后台剧详情读不到，先确认演示数据已灌（scripts/seed_demo.sql）"

echo "== 生成样片并登记转码 =="
IFS=',' read -r -a DRAMAS <<< "$DRAMA_IDS"
IFS=',' read -r -a EPS <<< "$EPISODE_NOS"
QUEUED=""

for d in "${DRAMAS[@]}"; do
  detail="$(curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/v1/admin/dramas/$d")"
  code="$(json_get "$detail" 'd.get("code")')"
  if [[ "$code" != "0" ]]; then
    red "  剧 $d 读不到，跳过"; FAIL=$((FAIL + 1)); continue
  fi
  for e in "${EPS[@]}"; do
    epId="$(json_get "$detail" "next((x['id'] for x in d['data']['episodes'] if x['no']==$e), 0)")"
    if [[ "$epId" == "0" || -z "$epId" ]]; then
      printf "  · %s 第 %s 集不存在，跳过\n" "$d" "$e"
      continue
    fi
    ticket="$(curl -s -X POST "$BASE/api/v1/admin/episodes/$epId/upload-ticket" \
      -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
      -d '{"contentType":"video/mp4","ext":"mp4"}')"
    url="$(json_get "$ticket" 'd["data"]["uploadUrl"]' 2>/dev/null)"
    key="$(json_get "$ticket" 'd["data"]["key"]' 2>/dev/null)"
    if [[ -z "$url" || -z "$key" || "$url" == "None" ]]; then
      red "  ✗ ${d} 第 ${e} 集取上传票据失败"; FAIL=$((FAIL + 1)); continue
    fi
    putCode="$(curl -s -o /dev/null -w '%{http_code}' -X PUT \
      -H 'Content-Type: video/mp4' --data-binary "@$SAMPLE" "$url")"
    if [[ "$putCode" != "200" ]]; then
      red "  ✗ ${d} 第 ${e} 集上传失败（HTTP ${putCode}）"; FAIL=$((FAIL + 1)); continue
    fi
    up="$(curl -s -X POST "$BASE/api/v1/admin/episodes/$epId/uploaded" \
      -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
      -d "{\"key\":\"$key\"}")"
    taskId="$(json_get "$up" 'd.get("data",{}).get("taskId",0)')"
    if [[ "$taskId" == "0" || -z "$taskId" ]]; then
      red "  ✗ ${d} 第 ${e} 集登记转码失败：$up"; FAIL=$((FAIL + 1)); continue
    fi
    green "  ✓ ${d} 第 ${e} 集已入队（task ${taskId}）"
    QUEUED="${QUEUED}${d}:${e} "
  done
done

[[ -n "$QUEUED" ]] || die "没有任务入队，退出"

echo "== 等 Worker 转码（最多 ${WAIT_SECS}s）=="
deadline=$(( $(date +%s) + WAIT_SECS ))
while :; do
  pending=0
  for pair in $QUEUED; do
    d="${pair%%:*}"
    e="${pair##*:}"
    snap="$(curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/v1/admin/dramas/$d")"
    st="$(json_get "$snap" "next((x['status'] for x in d['data']['episodes'] if x['no']==$e), -1)" 2>/dev/null)"
    # 1=就绪，其余（0 待转码 / 2 失败 / 3 下线）都算未就绪
    [[ "$st" == "1" ]] || pending=$((pending + 1))
  done
  [[ "$pending" == "0" ]] && break
  if (( $(date +%s) >= deadline )); then
    red "超时：还有 ${pending} 集未就绪，看后端日志 /tmp/yc-server.log 里的 transcode 记录"
    exit 1
  fi
  sleep 5
done

for pair in $QUEUED; do PASS=$((PASS + 1)); done
green "全部就绪：${PASS} 集已可播放（失败 ${FAIL}）"
echo "打开 http://localhost:5173/ 验收；付费集解锁后应直接进播放器。"