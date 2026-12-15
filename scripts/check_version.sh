#!/usr/bin/env bash
# 版本号一致性检查：根目录 VERSION 是唯一来源，其余都得跟它一致。
#
#   ./scripts/check_version.sh
#
# 曾经后台写 v1.6.0、H5 还停在 v0.1.0、后端 pom 是 0.1.0，三处各说各话。
# 现在发版只改 VERSION（外加 pom 里的 <version>），其余全部由它派生。
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

fail=0
want="$(tr -d '[:space:]' < VERSION)"

check() {
  local label="$1" got="$2"
  if [[ "$got" == "$want" ]]; then
    printf '  %-28s %s\n' "$label" "$got"
  else
    printf '  ✗ %-26s %s（应为 %s）\n' "$label" "$got" "$want"
    fail=1
  fi
}

# semver 粗校验：只允许 x.y.z，发版时手滑写成 v1.6 会在这里被拦下
if [[ ! "$want" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
  printf '  ✗ VERSION 格式不对：%s\n' "$want"
  fail=1
fi

echo "== 版本号一致性（VERSION=${want}）=="

pom_version="$(python3 - <<'PY'
import re
src = open('server/pom.xml', encoding='utf-8').read()
m = re.search(r'<artifactId>yichen-drama-server</artifactId>.*?<version>([^<]+)</version>', src, re.S)
print(m.group(1) if m else 'NOT-FOUND')
PY
)"
check "server/pom.xml" "$pom_version"

pkg() { python3 -c "import json,sys; print(json.load(open(sys.argv[1], encoding='utf-8'))['version'])" "$1"; }
check "web-h5/package.json" "$(pkg web-h5/package.json)"
check "web-admin/package.json" "$(pkg web-admin/package.json)"
check "web-h5/package-lock.json" "$(pkg web-h5/package-lock.json)"
check "web-admin/package-lock.json" "$(pkg web-admin/package-lock.json)"

# 前端不再手写版本：两个 vite.config 都读 ../VERSION，about.ts 用注入值
if ! grep -q "'../VERSION'" web-h5/vite.config.ts || ! grep -q "'../VERSION'" web-admin/vite.config.ts; then
  echo "  ✗ 两个 vite.config 都应从根目录 VERSION 读取版本"
  fail=1
fi
if grep -Eq "version:\s*['\"][0-9]+\.[0-9]+\.[0-9]+['\"]" web-h5/src/content/about.ts; then
  echo "  ✗ web-h5/src/content/about.ts 不该手写版本号，应用 __APP_VERSION__"
  fail=1
fi

if [[ $fail -ne 0 ]]; then
  printf '\033[31m版本号不一致 ✗\033[0m\n'
  exit 1
fi
printf '\033[32m版本号一致 ✔\033[0m\n'