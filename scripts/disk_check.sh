#!/usr/bin/env bash
# 磁盘与备份健康检查（P8-03）：上线清单 D-06 的判据在这里落成命令。
#   ./scripts/disk_check.sh
#   DISK_MAX_PERCENT=90 BACKUP_MAX_AGE_HOURS=48 ./scripts/disk_check.sh
# 退出码 0 正常；1 有项超标（会逐条打印原因）。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$ROOT/backups}"
DB="${MYSQL_DATABASE:-yichen_drama}"
MAX_PERCENT="${DISK_MAX_PERCENT:-85}"
MAX_AGE_HOURS="${BACKUP_MAX_AGE_HOURS:-36}"
# 检查哪个路径的磁盘：默认仓库所在盘（视频与数据库卷通常同盘，生产用 DISK_PATH 指定）
DISK_PATH="${DISK_PATH:-$ROOT}"

green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }
warn() { printf "\033[33m%s\033[0m\n" "$1"; }

FAIL=0

# 1) 磁盘使用率
used=$(df -Pk "$DISK_PATH" | awk 'NR==2 {gsub("%","",$5); print $5}')
if (( used > MAX_PERCENT )); then
  red "磁盘 $DISK_PATH 已用 ${used}%，超过阈值 ${MAX_PERCENT}%"
  FAIL=1
else
  green "磁盘 $DISK_PATH 已用 ${used}%（阈值 ${MAX_PERCENT}%）"
fi

# 2) 备份目录体积与最新备份年龄
if [[ ! -d "$BACKUP_DIR" ]]; then
  red "备份目录不存在：${BACKUP_DIR}（还没跑过 ./scripts/backup.sh）"
  FAIL=1
else
  size=$(du -sh "$BACKUP_DIR" 2>/dev/null | awk '{print $1}')
  latest=$(find "$BACKUP_DIR" -maxdepth 1 -name "${DB}-*.sql.gz" -type f 2>/dev/null | sort | tail -1)
  if [[ -z "$latest" ]]; then
    red "备份目录里没有 ${DB}-*.sql.gz"
    FAIL=1
  else
    age_hours=$(python3 - "$latest" <<'PY'
import os, sys, time
print(int((time.time() - os.path.getmtime(sys.argv[1])) // 3600))
PY
)
    if (( age_hours > MAX_AGE_HOURS )); then
      red "最新备份已是 ${age_hours} 小时前（阈值 ${MAX_AGE_HOURS}h）：$(basename "$latest")"
      FAIL=1
    else
      green "最新备份 ${age_hours} 小时前，备份目录共 $size"
    fi
  fi
fi

# 3) 数据库体积（提示用，不判失败）：视频在对象存储，这里只看 MySQL
if command -v docker >/dev/null 2>&1; then
  db_size=$(docker exec -e MYSQL_PWD="${MYSQL_ROOT_PASSWORD:-root_pwd}" "${MYSQL_CONTAINER:-yc-mysql}" \
    mysql -uroot -N -B -e "SELECT ROUND(SUM(data_length+index_length)/1024/1024,1) FROM information_schema.tables WHERE table_schema='$DB'" 2>/dev/null || true)
  [[ -n "$db_size" && "$db_size" != "NULL" ]] && echo "数据库 $DB 体积约 ${db_size} MB"
fi

if (( FAIL != 0 )); then
  exit 1
fi
green "检查通过"