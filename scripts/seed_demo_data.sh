#!/usr/bin/env bash
# 只灌演示数据（不含视频）：元数据 + 播放/解锁/埋点/注册用户。
# 跑完页面能打开、后台看板有数据；点播放会提示「这一集还在转码」，补视频跑 ./scripts/seed_media.sh。
#
#   ./scripts/seed_demo_data.sh
#
# 谁在用：`seed_all.sh`（灌元数据那一步）、`check.sh --full`（集成测试清空内容表之后）。
# 幂等：每份 SQL 自己先删后插，重复执行结果一致。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MYSQL_CONTAINER="${YC_MYSQL_CONTAINER:-yc-mysql}"
MYSQL_USER="${YC_MYSQL_USER:-root}"
MYSQL_PWD="${YC_MYSQL_PWD:-root_pwd}"
DB="${YC_MYSQL_DATABASE:-yichen_drama}"

if ! docker ps --format '{{.Names}}' | grep -qx "$MYSQL_CONTAINER"; then
  echo "容器 $MYSQL_CONTAINER 没在跑，先起依赖：cd deploy && docker compose up -d mysql redis rustfs" >&2
  exit 2
fi

load() {
  local file="$1" label="$2"
  docker exec -i "$MYSQL_CONTAINER" mysql "-u$MYSQL_USER" "-p$MYSQL_PWD" \
    "--default-character-set=utf8mb4" "$DB" <"$file" 2>/dev/null \
    || { echo "灌「$label」失败：$file" >&2; exit 1; }
  echo "  ✓ $label"
}

echo "== 灌演示数据 =="
load "$ROOT/scripts/seed_demo.sql" "内容元数据（6 部剧 / 13 集）"
# 以下三份是后台看板、漏斗、分群页的演示数据，缺了就只是空图
load "$ROOT/scripts/demo-play-log.sql" "播放与解锁（30 天，uid 9001–9600）"
load "$ROOT/scripts/demo-app-event.sql" "付费墙埋点与补单"
load "$ROOT/scripts/demo-segments.sql" "注册用户与分群（uid 8001–8060）"

echo
echo "完成。剧集状态为「待转码」——要能播再跑 ./scripts/seed_media.sh（约 5 分钟真实转码）"