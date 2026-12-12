#!/usr/bin/env bash
# 一条命令把演示环境准备好：灌元数据 + 生成样片并转码，跑完页面就能正常播放。
#
#   ./scripts/seed_all.sh            # 全量：6 部剧的每部前 2 集
#   ./scripts/seed_all.sh --meta    # 只灌元数据（集都是「待转码」状态，不生成视频）
#
# 前置：MySQL/Redis/RustFS 已起、后端 8080 在跑。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MYSQL_CONTAINER="${YC_MYSQL_CONTAINER:-yc-mysql}"
MYSQL_USER="${YC_MYSQL_USER:-root}"
MYSQL_PWD="${YC_MYSQL_PWD:-root_pwd}"
DB="${YC_MYSQL_DATABASE:-yichen_drama}"

if ! docker ps --format '{{.Names}}' | grep -qx "$MYSQL_CONTAINER"; then
  echo "容器 $MYSQL_CONTAINER 没在跑，先起依赖：cd deploy && docker compose up -d mysql redis rustfs" >&2
  exit 2
fi

echo "== 灌演示元数据 =="
docker exec -i "$MYSQL_CONTAINER" mysql "-u$MYSQL_USER" "-p$MYSQL_PWD" "--default-character-set=utf8mb4" "$DB" \
  < "$ROOT/scripts/seed_demo.sql" 2>/dev/null || {
    echo "灌数据失败，检查数据库连接与 seed_demo.sql" >&2
    exit 1
  }
echo "  完成：6 部剧 / 10 集（集状态为待转码）"

if [[ "${1:-}" == "--meta" ]]; then
  echo "只灌元数据：页面能打开，点播放会提示「这一集还在转码」。要能播请再跑 ./scripts/seed_media.sh"
  exit 0
fi

echo "== 生成样片并转码（需要后端与 ffmpeg）=="
"$ROOT/scripts/seed_media.sh"

echo
echo "完成。验收地址："
echo "  观众端 http://localhost:5173/"
echo "  后台   http://localhost:5174/   （admin / yc-admin-dev-2026）"