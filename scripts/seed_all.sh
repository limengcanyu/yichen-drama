#!/usr/bin/env bash
# 一条命令把演示环境准备好：灌演示数据 + 生成样片并转码，跑完页面就能正常播放。
#
#   ./scripts/seed_all.sh            # 全量：6 部剧的全部集
#   ./scripts/seed_all.sh --meta    # 只灌数据（集都是「待转码」状态，不生成视频）
#
# 前置：MySQL/Redis/RustFS 已起、后端 8080 在跑。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "== 灌演示数据（元数据 + 播放/埋点/分群）=="
"$ROOT/scripts/seed_demo_data.sh"

if [[ "${1:-}" == "--meta" ]]; then
  exit 0
fi

echo "== 生成样片并转码（需要后端与 ffmpeg）=="
"$ROOT/scripts/seed_media.sh"

echo
echo "完成。验收地址："
echo "  观众端 http://localhost:5173/"
echo "  后台   http://localhost:5174/   （admin / yc-admin-dev-2026）"