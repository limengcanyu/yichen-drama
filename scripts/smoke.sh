#!/usr/bin/env bash
# 接口冒烟：后端跑起来之后执行，走一遍真实主链路。
#   ./scripts/smoke.sh
# 前置：deploy 依赖已启动、后端 8080 在跑、演示数据存在、演示片源已就绪（缺了会提前说清楚）。
# 特性：每次用随机手机号注册，重复执行不会互相干扰，也不污染已有账号。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE="${YC_SMOKE_BASE:-http://localhost:8080}"
ADMIN_USER="${YC_ADMIN_USER:-admin}"
ADMIN_PWD="${YC_ADMIN_PASSWORD:-yc-admin-dev-2026}"
BODY="$(mktemp)"
trap 'rm -f "$BODY"' EXIT

PASS=0
FAIL=0
green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }

check() { # check 名称 实际 期望
  if [[ "$2" == "$3" ]]; then
    green "  ✓ $1"
    PASS=$((PASS + 1))
  else
    red "  ✗ $1（期望 $3，实际 $2）"
    FAIL=$((FAIL + 1))
  fi
}

api() { # api METHOD PATH [TOKEN] [JSON]
  local method="$1" path="$2" token="${3:-}" body="${4:-}"
  local args=(-s -o "$BODY" -w '%{http_code}' -X "$method" "$BASE$path")
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$body" ]] && args+=(-H 'Content-Type: application/json' -d "$body")
  curl "${args[@]}"
}

jget() { # jget a.b.0.c —— 从上一个响应里取字段，取不到输出空
  python3 - "$BODY" "$1" <<'PY' 2>/dev/null || true
import json, sys
d = json.load(open(sys.argv[1]))
for key in sys.argv[2].split('.'):
    d = d[int(key)] if key.isdigit() else d[key]
print(d if not isinstance(d, (dict, list)) else json.dumps(d, ensure_ascii=False))
PY
}

echo "== 环境检查 =="
code=$(curl -s -o /dev/null -w '%{http_code}' "$BASE/actuator/health")
if [[ "$code" != "200" ]]; then
  red "后端未就绪（$BASE/actuator/health -> ${code}）"
  echo "先启动：cd server && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local"
  echo "依赖：  cd deploy && docker compose up -d"
  exit 1
fi
green "  ✓ 后端健康"

# 片源就绪探测：seed_demo.sql 只写元数据，不写对象存储里的视频。
# 不先查这一项，后面的上报进度 / 解锁付费集 / 余额会连着报 409 与数字对不上，看着像接口坏了。
code=$(api GET /api/v1/play/9301/episodes/1)
if [[ "$code" == "409" ]]; then
  red "  演示片源未就绪（9301 第 1 集还在待转码）"
  echo "先跑：./scripts/seed_media.sh        # 走真实链路生成样片并等 Worker 转码"
  echo "只想补一部：./scripts/seed_media.sh 9301"
  exit 1
fi
if [[ "$code" == "404" ]]; then
  red "  演示数据缺失（9301 剧不存在）"
  echo "先灌种子：mysql ... < scripts/seed_demo.sql（或 ./scripts/seed_all.sh）"
  exit 1
fi
green "  ✓ 演示片源就绪"

echo "== 观众端主链路 =="
PHONE="139$(printf '%08d' $((RANDOM * RANDOM % 100000000)))"

code=$(api POST /api/v1/auth/sms-code "" "{\"phone\":\"$PHONE\"}")
check "发送验证码" "$code" 200
CODE=$(jget data.debugCode)
check "拿到调试验证码" "$([[ -n "$CODE" ]] && echo yes)" "yes"

code=$(api POST /api/v1/auth/login "" "{\"phone\":\"$PHONE\",\"code\":\"$CODE\"}")
check "验证码登录" "$code" 200
TOKEN=$(jget data.accessToken)
check "拿到访问令牌" "$([[ -n "$TOKEN" ]] && echo yes)" "yes"

code=$(api GET /api/v1/user/me "$TOKEN")
check "我的信息" "$code" 200

code=$(api GET /api/v1/content/categories)
check "分类列表" "$code" 200

code=$(api GET "/api/v1/content/dramas?page=1&size=10")
check "剧列表" "$code" 200

code=$(api GET /api/v1/content/dramas/9301 "$TOKEN")
check "剧详情 9301" "$code" 200
if [[ "$code" != "200" ]]; then
  red "    演示数据缺失，先跑：./scripts/check.sh --full"
fi

code=$(api GET /api/v1/play/9301/episodes/1)
check "免费集匿名播放" "$code" 200
URL=$(jget data.masterUrl)
check "播放地址非空" "$([[ -n "$URL" ]] && echo yes)" "yes"

code=$(api POST /api/v1/playback/progress "$TOKEN" '{"dramaId":9301,"episodeNo":1,"positionSec":2,"durationSec":4}')
check "上报播放进度" "$code" 200

code=$(api POST /api/v1/user/favorites "$TOKEN" '{"dramaId":9301,"favorite":true}')
check "追剧" "$code" 200
code=$(api POST /api/v1/user/favorites "$TOKEN" '{"dramaId":9301,"favorite":true}')
check "追剧幂等" "$code" 200
code=$(api GET /api/v1/user/favorites "$TOKEN")
check "我的追剧" "$code" 200

echo "== 金币与解锁 =="
code=$(api GET /api/v1/wallet/account "$TOKEN")
check "金币账户" "$code" 200
BAL=$(jget data.balance)
check "新人赠 60 金币" "$BAL" "60"

code=$(api POST /api/v1/wallet/unlock "$TOKEN" '{"dramaId":9301,"episodeNo":2}')
check "解锁付费集" "$code" 200
COST=$(jget data.cost)
check "扣除 30 金币" "$COST" "30"
code=$(api POST /api/v1/wallet/unlock "$TOKEN" '{"dramaId":9301,"episodeNo":2}')
check "重复解锁幂等" "$code" 200
LEFT=$(jget data.balance)
check "余额 30 不再扣" "$LEFT" "30"

echo "== 充值 =="
code=$(api GET /api/v1/orders/packages)
check "充值套餐" "$code" 200
code=$(api POST /api/v1/orders "$TOKEN" '{"packageId":2}')
check "创建订单" "$code" 200
ORDER_NO=$(jget data.orderNo)
check "拿到订单号" "$([[ -n "$ORDER_NO" ]] && echo yes)" "yes"

code=$(api POST "/api/v1/orders/$ORDER_NO/mock-pay" "$TOKEN")
check "模拟支付" "$code" 200
code=$(api GET /api/v1/wallet/account "$TOKEN")
check "充值到账" "$code" 200
BAL=$(jget data.balance)
check "余额 1830" "$BAL" "1830"

echo "== 后台与令牌隔离 =="
code=$(api POST /api/v1/admin/auth/login "" "{\"username\":\"$ADMIN_USER\",\"password\":\"$ADMIN_PWD\"}")
check "后台登录" "$code" 200
ADMIN_TOKEN=$(jget data.token)
check "拿到后台令牌" "$([[ -n "$ADMIN_TOKEN" ]] && echo yes)" "yes"

code=$(api GET /api/v1/admin/auth/me "$ADMIN_TOKEN")
check "后台我的信息" "$code" 200

code=$(api GET "/api/v1/admin/dramas?page=1&size=5" "$ADMIN_TOKEN")
check "后台剧列表" "$code" 200

code=$(api GET /api/v1/admin/dramas/9301 "$ADMIN_TOKEN")
check "后台剧详情" "$code" 200
code=$(api GET /api/v1/admin/auth/me "$TOKEN")
check "观众令牌进不了后台" "$code" 401
code=$(api GET /api/v1/user/me "$ADMIN_TOKEN")
check "后台令牌进不了观众端" "$code" 401

echo "== 对账接口鉴权 =="
code=$(api POST /api/v1/system/reconcile/run)
check "无密钥被拒" "$code" 403

echo
if [[ $FAIL -eq 0 ]]; then
  green "冒烟全部通过（$PASS 项）✔"
  exit 0
else
  red "冒烟失败 $FAIL 项 / 通过 $PASS 项 ✘"
  exit 1
fi