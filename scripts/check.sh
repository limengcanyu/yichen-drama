#!/usr/bin/env bash
# 一键回归：提交前跑这个，别靠记性。
#   ./scripts/check.sh         后端默认全量 + 前端类型检查/单测/构建
#   ./scripts/check.sh --full  再加七组门控（真库/Redis/RustFS/转码/Worker/播放/登录），
#                              跑完自动灌回演示数据（含播放/埋点/分群）并重生成数据字典
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
FULL=0
[[ "${1:-}" == "--full" ]] && FULL=1

green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }

run_backend() {
  local label="$1"
  shift
  echo "== 后端：${label} =="
  local log
  log="$(mktemp)"
  if ( cd "$ROOT/server" && ./mvnw -o test "$@" >"$log" 2>&1 ); then
    grep -E "^\[INFO\] Tests run: [0-9]+, Failures" "$log" | tail -1 || echo "（没抓到统计行，但构建成功）"
  else
    red "后端测试失败（${label}）"
    grep -E "Tests run:|FAIL|ERROR\]" "$log" | tail -30
    rm -f "$log"
    exit 1
  fi
  rm -f "$log"
}

echo "== 文档：设计稿索引与内链 =="
python3 "$ROOT/scripts/check_docs.py"

echo "== 版本号：VERSION 与各处派生值 =="
"$ROOT/scripts/check_version.sh"

run_backend "默认全量"

if [[ $FULL -eq 1 ]]; then
  run_backend "七组门控齐开" \
    -Dyc.it.storage=true -Dyc.it.transcode=true -Dyc.it.db=true \
    -Dyc.it.worker=true -Dyc.it.play=true -Dyc.it.redis=true -Dyc.it.auth=true

  echo "== 灌回演示数据（集成测试会清空内容表）=="
  # 内容表被清空后，后台的播放明细 / 漏斗 / 分群都会变成空图，一次灌回更省事
  "$ROOT/scripts/seed_demo_data.sh" | sed 's/^/  /'
  echo "  剧集是可播还是「待转码」取决于对象存储里有没有视频，补媒体跑 ./scripts/seed_media.sh"
  python3 "$ROOT/scripts/gen_data_dictionary.py" | tail -1

  echo "== 备份与恢复演练（P8-03）=="
  "$ROOT/scripts/backup.sh"
  "$ROOT/scripts/restore_drill.sh"
  "$ROOT/scripts/disk_check.sh"
fi

echo "== 前端：静态检查 =="
( cd "$ROOT/web-h5" && npm run lint 2>&1 | tail -5 )

echo "== 前端：类型检查 =="
( cd "$ROOT/web-h5" && npx vue-tsc --noEmit )

echo "== 前端：单测 =="
( cd "$ROOT/web-h5" && npx vitest run )

echo "== 前端：生产构建 =="
( cd "$ROOT/web-h5" && npm run build 2>&1 | tail -5 )

echo "== 后台：静态检查 =="
( cd "$ROOT/web-admin" && npm run lint 2>&1 | tail -5 )

echo "== 后台：类型检查 =="
( cd "$ROOT/web-admin" && npx vue-tsc --noEmit )

echo "== 后台：单测 =="
( cd "$ROOT/web-admin" && npx vitest run )

echo "== 后台：生产构建 =="
( cd "$ROOT/web-admin" && npm run build 2>&1 | tail -5 )

green "全部通过 ✔"