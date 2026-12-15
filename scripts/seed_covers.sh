#!/usr/bin/env bash
# 演示封面准备：把仓库里的演示封面传进对象存储，并写回剧的 cover_key。
#
#   ./scripts/seed_covers.sh                # 默认 5 部上线剧
#   ./scripts/seed_covers.sh 9301,9304      # 只补两部
#
# 前置：MySQL/Redis/RustFS 已起、后端 8080 在跑、已灌 seed_demo.sql。
# 为什么需要它：seed 只写元数据，cover_key 是空的。H5 有 /covers/<id>.jpg 本地兜底，
# 看着像有封面；后台没有兜底，剧集列表和编辑页只能是「首字方块 / 暂无封面」，
# 运营看不到自己也改不了。这里走真实链路（票据 → 直传 → 登记）把封面补上，
# 后台与 H5 就都从 coverUrl 出图，兜底图退回真正的兜底用途。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE="${YC_SEED_MEDIA_BASE:-http://localhost:8080}"
ADMIN_USER="${YC_ADMIN_USER:-admin}"
ADMIN_PWD="${YC_ADMIN_PASSWORD:-yc-admin-dev-2026}"
DRAMA_IDS="${1:-9301,9302,9304,9305,9306}"
COVER_DIR="${YC_SEED_COVER_DIR:-$ROOT/web-h5/public/covers}"

PASS=0
FAIL=0
green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }
die() { red "$1"; exit 2; }

command -v python3 >/dev/null 2>&1 || die "找不到 python3"
[[ -d "$COVER_DIR" ]] || die "封面目录不存在：$COVER_DIR"

TOKEN="$(curl -s -X POST "$BASE/api/v1/admin/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"$ADMIN_USER\",\"password\":\"$ADMIN_PWD\"}" \
  | python3 -c 'import sys,json;d=json.load(sys.stdin);print(d.get("data",{}).get("token",""))')"
[[ -n "$TOKEN" ]] || die "后台登录失败，检查 $ADMIN_USER / 密码与后端是否在跑"

json_get() { # json_get <json> <python 表达式，d 为根对象>
  python3 -c "import sys,json;d=json.loads(sys.argv[1]);print($2)" "$1"
}

echo "== 上传演示封面 =="
IFS=',' read -r -a DRAMAS <<< "$DRAMA_IDS"

for d in "${DRAMAS[@]}"; do
  cover="$COVER_DIR/$d.jpg"
  if [[ ! -f "$cover" ]]; then
    printf "  · %s 没有 $COVER_DIR/%s.jpg，跳过\n" "$d" "$d"
    continue
  fi

  ticket="$(curl -s -X POST "$BASE/api/v1/admin/dramas/$d/cover-ticket" \
    -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
    -d '{"contentType":"image/jpeg","ext":"jpg"}')"
  url="$(json_get "$ticket" 'd["data"]["uploadUrl"]' 2>/dev/null)"
  key="$(json_get "$ticket" 'd["data"]["key"]' 2>/dev/null)"
  if [[ -z "$url" || -z "$key" || "$url" == "None" ]]; then
    red "  ✗ ${d} 取封面上传票据失败：$ticket"; FAIL=$((FAIL + 1)); continue
  fi

  putCode="$(curl -s -o /dev/null -w '%{http_code}' -X PUT \
    -H 'Content-Type: image/jpeg' --data-binary "@$cover" "$url")"
  if [[ "$putCode" != "200" ]]; then
    red "  ✗ ${d} 封面直传失败（HTTP ${putCode}）"; FAIL=$((FAIL + 1)); continue
  fi

  up="$(curl -s -X POST "$BASE/api/v1/admin/dramas/$d/cover-uploaded" \
    -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
    -d "{\"key\":\"$key\"}")"
  if [[ "$(json_get "$up" 'd.get("code")')" != "0" ]]; then
    red "  ✗ ${d} 封面登记失败：$up"; FAIL=$((FAIL + 1)); continue
  fi

  green "  ✓ ${d} 封面已登记（${key}）"
  PASS=$((PASS + 1))
done

# 回查一遍：coverUrl 有值才算真的能显示
echo "== 回查 coverUrl =="
for d in "${DRAMAS[@]}"; do
  snap="$(curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/v1/admin/dramas/$d")"
  cu="$(json_get "$snap" 'd["data"].get("coverUrl") or ""')"
  if [[ -n "$cu" ]]; then
    green "  ✓ ${d} coverUrl 可签发"
  else
    red "  ✗ ${d} 还是没有 coverUrl（cover_key 为空？）"; FAIL=$((FAIL + 1))
  fi
done

if (( FAIL > 0 )); then
  red "完成：${PASS} 部成功，${FAIL} 项失败"
  exit 1
fi
green "全部完成：${PASS} 部剧的封面已可从对象存储签发"
echo "后台 http://localhost:5174/dramas 与 H5 首页都应显示真实封面。"