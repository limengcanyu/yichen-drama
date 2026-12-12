#!/usr/bin/env bash
# 清除演示数据（P8-04）：把 seed_demo.sql 灌进来的 6 部剧连同观看记录一并删掉。
#   ./scripts/purge_demo_data.sh          # 只预览，不动数据
#   ./scripts/purge_demo_data.sh --yes    # 真删
# 只按固定 ID 列表删，不做模糊匹配；生产库本来就不该有这些 ID。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DB="${MYSQL_DATABASE:-yichen_drama}"
CONTAINER="${MYSQL_CONTAINER:-yc-mysql}"
DB_USER="${MYSQL_ROOT_USER:-root}"
DB_PWD="${MYSQL_ROOT_PASSWORD:-root_pwd}"
IDS="${DEMO_DRAMA_IDS:-9301,9302,9303,9304,9305,9306}"
REDIS_CONTAINER="${REDIS_CONTAINER:-yc-redis}"

green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }

APPLY=0
[[ "${1:-}" == "--yes" ]] && APPLY=1

sql() { docker exec -i -e MYSQL_PWD="$DB_PWD" "$CONTAINER" \
          mysql -u"$DB_USER" -N -B --default-character-set=utf8mb4 "$DB" -e "$1" </dev/null; }
count() { sql "SELECT COUNT(*) FROM $1 WHERE drama_id IN ($IDS)"; }

# 顺序即依赖顺序：先删观看记录，再删剧集，最后删剧
TABLES=(play_log play_record unlock_record favorite transcode_task episode)

echo "== 演示数据清点（drama_id in ${IDS}）=="
total=0
for t in "${TABLES[@]}"; do
  n=$(count "$t")
  total=$((total + n))
  printf '%-16s %8s 行\n' "$t" "$n"
done
dramas=$(sql "SELECT COUNT(*) FROM drama WHERE id IN ($IDS)")
printf '%-16s %8s 行\n' "drama" "$dramas"
total=$((total + dramas))

if (( total == 0 )); then
  green "没有演示数据，不需要清理"
  exit 0
fi

if (( APPLY == 0 )); then
  echo
  echo "以上共 $total 行将被删除。确认后重跑："
  echo "  ./scripts/purge_demo_data.sh --yes"
  exit 0
fi

echo "== 执行删除 =="
for t in "${TABLES[@]}"; do
  sql "DELETE FROM $t WHERE drama_id IN ($IDS)"
done
sql "DELETE FROM drama WHERE id IN ($IDS)"

echo "== 清理热度缓存（播放增量在 Redis 里，留着会让榜单指向已删的剧）=="
if docker exec "$REDIS_CONTAINER" redis-cli ping >/dev/null 2>&1; then
  keys=$(docker exec "$REDIS_CONTAINER" redis-cli --scan --pattern 'yc:v1:heat:*' 2>/dev/null | wc -l | tr -d ' ')
  if (( keys > 0 )); then
    docker exec "$REDIS_CONTAINER" redis-cli --scan --pattern 'yc:v1:heat:*' 2>/dev/null \
      | while read -r k; do docker exec "$REDIS_CONTAINER" redis-cli del "$k" >/dev/null; done
    echo "已清理 $keys 个热度键（下次访问会按库重新计算）"
  fi
else
  echo "Redis 不可达，跳过缓存清理；上线后跑一次热度重算即可"
fi

echo "== 复查 =="
left=0
for t in "${TABLES[@]}"; do
  n=$(count "$t"); left=$((left + n))
done
left=$((left + $(sql "SELECT COUNT(*) FROM drama WHERE id IN ($IDS)")))
if (( left == 0 )); then
  green "清理完成，演示数据已全部移除"
else
  red "仍有 $left 行残留：可能有外键或新表关联到这些剧，需要人工确认"
  exit 1
fi

echo "提醒：对象存储（RustFS/S3）里可能还有开发期上传的封面与源片，按 bucket 前缀确认后删除。"