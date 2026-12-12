#!/usr/bin/env bash
# 一条命令把本地开发环境拉起来。
#
#   ./scripts/dev.sh                # 依赖容器 + 后端 + 两个前端 + 演示数据
#   ./scripts/dev.sh --no-seed      # 不灌演示数据（只想看空壳）
#   ./scripts/dev.sh --meta-only    # 灌元数据但不生成视频（快，剧集显示「待转码」）
#   ./scripts/dev.sh --no-web       # 不起前端（CI 或只调后端时用）
#   ./scripts/dev.sh --stop         # 停掉本脚本起的后端与前端进程（不动容器）
#
# 已经起来的东西不会重复起：端口上有服务就复用，容器健康就跳过。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOGS="$ROOT/.logs"
PIDS="$ROOT/.logs/dev.pids"
ENV_FILE="$ROOT/deploy/.env"

SEED="all"
WEB=1
for arg in "$@"; do
  case "$arg" in
    --no-seed) SEED="none" ;;
    --meta-only) SEED="meta" ;;
    --no-web) WEB=0 ;;
    --stop) SEED="stop" ;;
    -h|--help) sed -n '2,9p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "未知参数：${arg}（--help 看用法）" >&2; exit 2 ;;
  esac
done

info() { printf "\033[36m%s\033[0m\n" "$1"; }
ok() { printf "\033[32m  ✓ %s\033[0m\n" "$1"; }
warn() { printf "\033[33m  ! %s\033[0m\n" "$1"; }
die() { printf "\033[31m%s\033[0m\n" "$1" >&2; exit 1; }

# ---------- --stop ----------
if [[ "$SEED" == "stop" ]]; then
  if [[ ! -f "$PIDS" ]]; then
    warn "没有记录到本脚本起的进程（.logs/dev.pids 不存在）"
  else
    while IFS= read -r line; do
      [[ -z "$line" ]] && continue
      pid="${line%% *}"
      name="${line#* }"
      if kill -0 "$pid" 2>/dev/null; then
        kill "$pid" 2>/dev/null && ok "已停止 ${name}（pid ${pid}）"
      else
        warn "${name} 已不在运行"
      fi
    done <"$PIDS"
    rm -f "$PIDS"
  fi
  # npm run dev / mvnw 只是包装脚本，真正的 vite 与 java 是它们的子进程，
  # 父进程一退子进程会变成孤儿继续占着端口。这里按本项目固定端口收尾。
  sleep 2
  leftover=""
  for p in 8080 5173 5174; do
    pid="$(lsof -ti "tcp:$p" -sTCP:LISTEN 2>/dev/null | tr '\n' ' ')"
    [[ -n "$pid" ]] && leftover="$leftover $pid"
  done
  if [[ -n "$leftover" ]]; then
    # shellcheck disable=SC2086
    kill $leftover 2>/dev/null
    sleep 2
    for p in 8080 5173 5174; do
      pid="$(lsof -ti "tcp:$p" -sTCP:LISTEN 2>/dev/null | tr '\n' ' ')"
      # shellcheck disable=SC2086
      [[ -n "$pid" ]] && kill -9 $pid 2>/dev/null
    done
    ok "已清理占用 8080/5173/5174 的残留进程"
  fi
  echo "容器还在跑，需要一并停：cd deploy && docker compose down"
  exit 0
fi

# ---------- 前置检查 ----------
info "== 检查环境 =="
command -v docker >/dev/null 2>&1 || die "缺 docker：https://docs.docker.com/get-docker/"
docker info >/dev/null 2>&1 || die "docker 没在运行，先启动 Docker Desktop"
ok "docker"
command -v java >/dev/null 2>&1 || die "缺 JDK 21（没有 java）"
JAVA_MAJOR="$(java -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)"
[[ "${JAVA_MAJOR:-0}" -ge 21 ]] || die "需要 JDK 21，当前 ${JAVA_MAJOR:-未知}"
ok "JDK ${JAVA_MAJOR}"
command -v node >/dev/null 2>&1 || die "缺 Node.js（建议 20+）"
ok "Node $(node -v)"
command -v ffmpeg >/dev/null 2>&1 || warn "缺 ffmpeg：演示视频转码与样片生成会失败（brew install ffmpeg）"
[[ -f "$ENV_FILE" ]] || { cp "$ROOT/deploy/.env.example" "$ENV_FILE" && ok "已从 .env.example 生成 deploy/.env"; }

mkdir -p "$LOGS"
: >"$PIDS"

# ---------- 依赖容器 ----------
info "== 依赖容器（MySQL / Redis / RustFS）=="
( cd "$ROOT/deploy" && docker compose up -d mysql redis rustfs >/dev/null 2>&1 ) \
  || die "docker compose up 失败，手动跑一次看报错：cd deploy && docker compose up -d mysql redis rustfs"
for i in $(seq 1 60); do
  unhealthy="$( cd "$ROOT/deploy" && docker compose ps --format '{{.Name}} {{.Health}}' 2>/dev/null \
    | awk '$2!="healthy" && $2!="" {print $1}' )"
  [[ -z "$unhealthy" ]] && break
  sleep 2
done
[[ -z "${unhealthy:-}" ]] && ok "三个容器都 healthy" || warn "仍有容器未 healthy：${unhealthy}（继续尝试启动应用）"

# ---------- 后端 ----------
wait_http() { # wait_http <url> <期望状态码集合> <秒数>
  local url="$1" want="$2" limit="$3" i code
  for i in $(seq 1 "$limit"); do
    code="$(curl -s -o /dev/null -w '%{http_code}' --max-time 2 "$url" 2>/dev/null)"
    [[ " $want " == *" $code "* ]] && return 0
    sleep 1
  done
  return 1
}

info "== 后端 :8080 =="
if wait_http "http://localhost:8080/api/v1/admin/audit-logs" "401 200" 2; then
  ok "8080 已有后端在跑，复用"
else
  ( cd "$ROOT/server" && nohup ./mvnw -q spring-boot:run -Dspring-boot.run.profiles=local \
      >"$LOGS/server.log" 2>&1 & echo "$! server" >>"$PIDS" )
  info "  首次启动要下载依赖并跑 Flyway 迁移，等最多 300 秒…"
  if wait_http "http://localhost:8080/api/v1/admin/audit-logs" "401 200" 300; then
    ok "后端已就绪"
  else
    echo "---- server.log 末 40 行 ----" >&2
    tail -40 "$LOGS/server.log" >&2
    die "后端没起来（等满 300 秒），日志见上"
  fi
fi

# ---------- 前端 ----------
start_front() { # start_front <目录> <端口> <名称>
  local dir="$1" port="$2" name="$3"
  if wait_http "http://localhost:$port/" "200" 1; then
    ok "$port 已有 $name 在跑，复用"
    return 0
  fi
  if [[ ! -d "$ROOT/$dir/node_modules" ]]; then
    info "  $name 首次运行，安装依赖…"
    ( cd "$ROOT/$dir" && npm install --no-fund --no-audit >"$LOGS/$name-install.log" 2>&1 ) \
      || die "$name 依赖安装失败，看 $LOGS/$name-install.log"
  fi
  ( cd "$ROOT/$dir" && nohup npm run dev >"$LOGS/$name.log" 2>&1 & echo "$! $name" >>"$PIDS" )
  if wait_http "http://localhost:$port/" "200" 90; then
    ok "$name 已就绪 :$port"
  else
    warn "$name 没起来，看日志：tail -30 $LOGS/$name.log"
  fi
}

if [[ "$WEB" == "1" ]]; then
  info "== 前端 =="
  start_front web-h5 5173 "web-h5"
  start_front web-admin 5174 "web-admin"
else
  warn "跳过前端（--no-web，CI 只跑后端与集成测试）"
fi

# ---------- 演示数据 ----------
case "$SEED" in
  all)
    info "== 演示数据（元数据 + 样片转码，首次约 1–2 分钟）=="
    "$ROOT/scripts/seed_all.sh" >"$LOGS/seed.log" 2>&1 \
      && ok "6 部剧 / 13 集已就绪" \
      || { warn "演示数据没跑完，看 $LOGS/seed.log；页面仍可打开，剧集会显示「待转码」"; tail -5 "$LOGS/seed.log"; }
    ;;
  meta)
    info "== 演示数据（只灌元数据）=="
    "$ROOT/scripts/seed_all.sh" --meta >"$LOGS/seed.log" 2>&1 && ok "元数据已灌" || warn "看 $LOGS/seed.log"
    ;;
  none)
    warn "跳过演示数据（--no-seed）"
    ;;
esac

cat <<EOF

$(printf "\033[32m%s\033[0m" "环境就绪")
  后端     http://localhost:8080/    （接口带 /api/v1 前缀）
  对象存储 http://localhost:19001/   ycadmin / yichen-drama-dev-secret
EOF
if [[ "$WEB" == "1" ]]; then
  cat <<EOF
  观众端   http://localhost:5173/
  运营后台 http://localhost:5174/     admin / yc-admin-dev-2026
EOF
fi
cat <<EOF

  日志：.logs/（server.log、web-h5.log、web-admin.log、seed.log）
  停止：./scripts/dev.sh --stop     再停容器：cd deploy && docker compose down
EOF