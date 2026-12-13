#!/usr/bin/env bash
# 把运行中的后端接口文档导出成仓库里的 docs/openapi.json。
#
#   ./scripts/gen-openapi.sh            # 生成（需要后端以 local profile 在 8080 上跑着）
#   ./scripts/gen-openapi.sh --check    # 只校验仓库里的文件是否还能解析（CI 用，不连后端）
#
# 为什么要落一份静态文件：开源读者克隆下来就能看接口全貌，不装 JDK、不起服务也能读；
# 同时它进 git，接口改动会在 diff 里显形，不会被悄悄改坏。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="$ROOT/docs/openapi.json"
BASE_URL="${YC_API_BASE:-http://127.0.0.1:8080}"

if [[ "${1:-}" == "--check" ]]; then
  python3 - "$OUT" <<'PY'
import json, sys
path = sys.argv[1]
with open(path, encoding='utf-8') as f:
    spec = json.load(f)
paths = spec.get('paths') or {}
ops = sum(1 for item in paths.values()
          for m in item if m in ('get', 'post', 'put', 'delete', 'patch'))
assert spec.get('openapi'), '缺 openapi 版本字段'
assert ops >= 60, f'接口数异常：{ops}'
missing_tags = [p for p, item in paths.items()
                for m, o in item.items()
                if m in ('get', 'post', 'put', 'delete', 'patch') and not o.get('tags')]
assert not missing_tags, f'这些接口没有分组：{missing_tags[:5]}'
print(f'openapi.json 正常：{len(paths)} 条路径 / {ops} 个操作')
PY
  exit 0
fi

if ! curl -fsS "$BASE_URL/api/v1/content/categories" >/dev/null 2>&1; then
  echo "后端没在 $BASE_URL 上跑，先用 ./scripts/dev.sh 或 ./mvnw spring-boot:run -Dspring-boot.run.profiles=local 起来" >&2
  exit 2
fi

tmp="$(mktemp)"
trap 'rm -f "$tmp"' EXIT
curl -fsS "$BASE_URL/v3/api-docs" -o "$tmp"

python3 - "$tmp" "$OUT" <<'PY'
import json, sys
src, dst = sys.argv[1], sys.argv[2]
with open(src, encoding='utf-8') as f:
    spec = json.load(f)
# 稳定排序，避免服务器启动顺序不同带来无意义的 diff
with open(dst, 'w', encoding='utf-8') as f:
    json.dump(spec, f, ensure_ascii=False, indent=2, sort_keys=True)
    f.write('\n')
paths = spec.get('paths') or {}
ops = sum(1 for item in paths.values()
          for m in item if m in ('get', 'post', 'put', 'delete', 'patch'))
print(f'已写入 docs/openapi.json：{len(paths)} 条路径 / {ops} 个操作')
PY

"$ROOT/scripts/gen-openapi.sh" --check