#!/usr/bin/env bash
# 备份恢复演练（P8-03）：把一份备份真的恢复到一个临时库，逐表核对行数，再删掉临时库。
#   ./scripts/restore_drill.sh                    # 用 backups/ 里最新一份
#   ./scripts/restore_drill.sh backups/xxx.sql.gz
# 退出码 0 表示这份备份可用；非 0 表示不可用，不要拿它当退路。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BACKUP_DIR="${BACKUP_DIR:-$ROOT/backups}"
DB="${MYSQL_DATABASE:-yichen_drama}"
CONTAINER="${MYSQL_CONTAINER:-yc-mysql}"
DB_USER="${MYSQL_ROOT_USER:-root}"
DB_PWD="${MYSQL_ROOT_PASSWORD:-root_pwd}"

green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }

file="${1:-}"
if [[ -z "$file" ]]; then
  file="$(find "$BACKUP_DIR" -maxdepth 1 -name "${DB}-*.sql.gz" -type f 2>/dev/null | sort | tail -1)"
  [[ -z "$file" ]] && { red "没有找到备份：先跑 ./scripts/backup.sh"; exit 1; }
fi
[[ -f "$file" ]] || { red "备份文件不存在：$file"; exit 1; }

sql() { # sql "语句" —— 以 root 身份执行，-N -B 便于脚本解析；断开标准输入防止吃掉循环数据
  docker exec -i -e MYSQL_PWD="$DB_PWD" "$CONTAINER" \
    mysql -u"$DB_USER" -N -B --default-character-set=utf8mb4 -e "$1" </dev/null
}

TMP_DB="${DB}_restore_$(date +%s)"
cleanup() { sql "DROP DATABASE IF EXISTS \`$TMP_DB\`" >/dev/null 2>&1 || true; }
trap cleanup EXIT

echo "== 恢复演练 =="
echo "备份文件：$file"

gzip -t "$file" 2>/dev/null || { red "文件损坏，gzip 校验不通过"; exit 1; }

sql "CREATE DATABASE \`$TMP_DB\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci" >/dev/null
if ! gzip -dc "$file" | docker exec -i -e MYSQL_PWD="$DB_PWD" "$CONTAINER" \
      mysql -u"$DB_USER" --default-character-set=utf8mb4 "$TMP_DB"; then
  red "恢复失败：导入过程报错（上面的 SQL 错误即为原因）"
  exit 1
fi

# 表结构核对：表名集合必须一致
src_tables="$(sql "SELECT table_name FROM information_schema.tables WHERE table_schema='$DB' AND table_type='BASE TABLE' ORDER BY table_name")"
bak_tables="$(sql "SELECT table_name FROM information_schema.tables WHERE table_schema='$TMP_DB' AND table_type='BASE TABLE' ORDER BY table_name")"
if [[ "$src_tables" != "$bak_tables" ]]; then
  red "表结构不一致："
  diff <(echo "$src_tables") <(echo "$bak_tables") || true
  exit 1
fi

# 行数核对：备份里每张表不得超过源库（多出来说明恢复到了错的库）
FAIL=0
printf '%-24s %10s %10s\n' "TABLE" "SOURCE" "BACKUP"
for t in $src_tables; do
  src=$(sql "SELECT COUNT(*) FROM \`$DB\`.\`$t\`")
  bak=$(sql "SELECT COUNT(*) FROM \`$TMP_DB\`.\`$t\`")
  flag=""
  if (( bak > src )); then
    flag="  <- 备份比源库多"
    FAIL=1
  fi
  printf '%-24s %10s %10s%s\n' "$t" "$src" "$bak" "$flag"
done

if (( FAIL != 0 )); then
  red "演练失败：存在行数异常的表，这份备份不能当退路"
  exit 1
fi

green "演练通过：$(echo "$bak_tables" | wc -l | tr -d ' ') 张表全部恢复，行数无异常；临时库已删除"