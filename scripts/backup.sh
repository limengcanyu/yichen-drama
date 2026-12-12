#!/usr/bin/env bash
# MySQL 全量备份（P8-03）：单事务一致性快照 → gzip 落盘 → 自检 → 清理过期备份。
#   ./scripts/backup.sh
#   BACKUP_DIR=/data/backups BACKUP_KEEP_DAYS=14 ./scripts/backup.sh
# 生产不跑 Docker 时：YC_MYSQL_MODE=client MYSQL_HOST=... MYSQL_PORT=... ./scripts/backup.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$ROOT/backups}"
KEEP_DAYS="${BACKUP_KEEP_DAYS:-7}"
DB="${MYSQL_DATABASE:-yichen_drama}"
MODE="${YC_MYSQL_MODE:-docker}"
CONTAINER="${MYSQL_CONTAINER:-yc-mysql}"
DB_USER="${MYSQL_ROOT_USER:-root}"
DB_PWD="${MYSQL_ROOT_PASSWORD:-root_pwd}"
MYSQL_HOST="${MYSQL_HOST:-127.0.0.1}"
MYSQL_PORT="${MYSQL_PORT:-3306}"

green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }

mkdir -p "$BACKUP_DIR"
ts="$(date +%Y%m%d-%H%M%S)"
out="$BACKUP_DIR/${DB}-${ts}.sql.gz"
tmp="$out.part"

dump() {
  # --single-transaction：InnoDB 一致性快照，不锁表，线上可直接跑
  local args=(--single-transaction --quick --routines --triggers --events
              --set-gtid-purged=OFF --default-character-set=utf8mb4 "$DB")
  if [[ "$MODE" == "docker" ]]; then
    docker exec -e MYSQL_PWD="$DB_PWD" "$CONTAINER" mysqldump -u"$DB_USER" "${args[@]}"
  else
    MYSQL_PWD="$DB_PWD" mysqldump -h"$MYSQL_HOST" -P"$MYSQL_PORT" -u"$DB_USER" "${args[@]}"
  fi
}

echo "== 备份 $DB =="
if ! dump | gzip -6 >"$tmp"; then
  rm -f "$tmp"
  red "备份失败：mysqldump 或 gzip 报错（库连不上？）"
  exit 1
fi

# 自检三条：能解压、体积合理、里面有建表语句。坏备份比没有备份更危险
if ! gzip -t "$tmp" 2>/dev/null; then
  rm -f "$tmp"
  red "备份自检失败：gzip 文件损坏"
  exit 1
fi
size=$(wc -c <"$tmp" | tr -d ' ')
if (( size < 1024 )); then
  rm -f "$tmp"
  red "备份自检失败：只有 ${size} 字节，库是空的还是连接串错了？"
  exit 1
fi
tables=$(gzip -dc "$tmp" | grep -c '^CREATE TABLE' || true)
if (( tables == 0 )); then
  rm -f "$tmp"
  red "备份自检失败：文件里没有 CREATE TABLE"
  exit 1
fi

mv "$tmp" "$out"

# 清理过期备份；只动自己生成的命名，不碰目录里别的东西
removed=$(find "$BACKUP_DIR" -maxdepth 1 -name "${DB}-*.sql.gz" -type f -mtime "+$KEEP_DAYS" -print -delete | wc -l | tr -d ' ')

human=$(du -h "$out" | cut -f1 | tr -d ' ')
green "备份完成：${out}（${human}，${tables} 张表）"
[[ "$removed" -gt 0 ]] && echo "清理过期备份：$removed 个（保留 ${KEEP_DAYS} 天）"
echo "下一步：./scripts/restore_drill.sh 验证这份备份真的能恢复"