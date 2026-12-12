#!/usr/bin/env bash
# 演示媒体准备：给 seed_demo.sql 里的剧集生成样片，走「后台上传票据 → 直传对象存储 → 登记转码 → Worker 转码」的真实链路。
#
#   ./scripts/seed_media.sh                # 默认 6 部剧的每部前 2 集（跳过草稿剧 9303）
#   ./scripts/seed_media.sh 9301           # 只补 9301 的前 2 集
#   ./scripts/seed_media.sh 9301,9304 1    # 只补两部剧的第 1 集
#
# 前置：MySQL/Redis/RustFS 已起、后端 8080 在跑（transcode.enabled=true 且机器上有 ffmpeg）、已灌 seed_demo.sql。
# 为什么需要它：seed 只写元数据，不写对象存储里的视频，所以剧集初始状态是「待转码」；
# 不跑这一步，页面能打开但一点播放就提示「这一集还在转码」。
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
BASE="${YC_SEED_MEDIA_BASE:-http://localhost:8080}"
ADMIN_USER="${YC_ADMIN_USER:-admin}"
ADMIN_PWD="${YC_ADMIN_PASSWORD:-yc-admin-dev-2026}"
DRAMA_IDS="${1:-9301,9302,9304,9305,9306}"
EPISODE_NOS="${2:-all}"
WAIT_SECS="${YC_SEED_MEDIA_WAIT:-420}"

PASS=0
FAIL=0
green() { printf "\033[32m%s\033[0m\n" "$1"; }
red() { printf "\033[31m%s\033[0m\n" "$1"; }
die() { red "$1"; exit 2; }

command -v ffmpeg >/dev/null 2>&1 || die "找不到 ffmpeg，先安装：brew install ffmpeg"
command -v python3 >/dev/null 2>&1 || die "找不到 python3"

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

# 演示片段：用仓库自带的剧集封面做「推拉 + 剧名/集号字幕」的 30 秒竖屏短片。
# 为什么不用真实剧集：开源仓库不能放有版权的片源；封面是自制/AI 生成的，可安全分发。
# 为什么是 30 秒：15 秒在播放页上进度条几乎没有存在感，拖动、续播、播完倒计时都看不出效果。
#
# 想换成自己的素材，用这几个环境变量，不用改代码：
#   YC_SEED_COVER_DIR  封面目录（默认 web-h5/public/covers，文件名是 <剧id>.jpg）
#   YC_SEED_FONT       指定中文字体文件（默认按 macOS / Linux 常见路径探测，找不到就不烧字幕）
#   YC_SEED_CLIP_SECS  片段时长，默认 30
#   YC_SEED_CLIP_CRF   x264 质量，默认 26（数字小更清晰、文件更大）
CLIP_SECS="${YC_SEED_CLIP_SECS:-30}"
COVER_DIR="${YC_SEED_COVER_DIR:-$ROOT/web-h5/public/covers}"
CLIP_CRF="${YC_SEED_CLIP_CRF:-26}"

FONT="${YC_SEED_FONT:-}"
[[ -n "$FONT" && ! -f "$FONT" ]] && die "YC_SEED_FONT 指向的文件不存在：$FONT"
[[ -z "$FONT" ]] && for cand in \
  "/System/Library/Fonts/Supplemental/Songti.ttc" \
  "/System/Library/Fonts/PingFang.ttc" \
  "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc" \
  "/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc" \
  "/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"; do
  [[ -f "$cand" ]] && { FONT="$cand"; break; }
done

# 兜底：没有封面或没有字体时退回色条，保证链路还能跑通
make_bars() { # make_bars <输出文件>
  ffmpeg -hide_banner -loglevel error -y \
    -f lavfi -i "testsrc=size=720x1280:rate=30:duration=8" \
    -f lavfi -i "sine=frequency=440:duration=8" \
    -c:v libx264 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest "$1" \
    || die "生成样片失败"
}

make_clip() { # make_clip <剧id> <集号> <剧名> <输出文件>
  local id="$1" ep="$2" title="$3" out="$4"
  local cover="$COVER_DIR/$id.jpg"
  if [[ ! -f "$cover" ]]; then
    make_bars "$out"
    return
  fi
  local safe
  safe="$(printf '%s' "$title" | tr -d "'\\")"
  # 运镜分三段：前 40% 推近、中段保持、后 40% 拉远或再推，避免一条直线走到底看不出变化。
  local F=$((CLIP_SECS * 30)) A=$((CLIP_SECS * 30 * 4 / 10)) B=$((CLIP_SECS * 30 * 6 / 10))
  local zoom xex yex
  case $(( (id + ep) % 3 )) in
    0) zoom="if(lte(on,$A),1.04+0.26*on/$A,if(lte(on,$B),1.30+0.02*(on-$A)/($B-$A),1.32-0.20*(on-$B)/($F-$B)))"
       xex="iw/2-(iw/zoom/2)"; yex="ih/2-(ih/zoom/2)" ;;
    1) zoom="if(lte(on,$A),1.30-0.24*on/$A,if(lte(on,$B),1.06,1.06+0.22*(on-$B)/($F-$B)))"
       xex="iw/2-(iw/zoom/2)"; yex="(ih-ih/zoom)*0.35" ;;
    *) zoom="1.12"; xex="(iw-iw/zoom)*(0.20+0.6*on/$F)"; yex="ih/2-(ih/zoom/2)" ;;
  esac
  local f="[0:v]fps=30,scale=1440:2560:force_original_aspect_ratio=increase:out_range=tv,crop=1440:2560"
  f="$f,zoompan=z='$zoom':x='$xex':y='$yex':d=1:s=720x1280:fps=30"
  f="$f,vignette=PI/5"
  if [[ -n "$FONT" ]]; then
    # 常驻（片头之后）：底部剧名 + 集号；片头那 3.5 秒让位给中部大字，免得同一行字出现两次
    f="$f,drawtext=fontfile=$FONT:text='$safe':fontsize=44:fontcolor=white:x=(w-text_w)/2:y=h-330:box=1:boxcolor=black@0.35:boxborderw=18:enable='gte(t,3.5)'"
    f="$f,drawtext=fontfile=$FONT:text='第 $ep 集':fontsize=28:fontcolor=white@0.85:x=(w-text_w)/2:y=h-262:enable='gte(t,3.5)'"
    # 片头 3.5 秒：中部大字剧名 + 品牌
    f="$f,drawtext=fontfile=$FONT:text='$safe':fontsize=62:fontcolor=white:x=(w-text_w)/2:y=(h-text_h)/2-40:box=1:boxcolor=black@0.45:boxborderw=24:enable='lt(t,3.5)'"
    f="$f,drawtext=fontfile=$FONT:text='易宸短剧 出品':fontsize=26:fontcolor=white@0.75:x=(w-text_w)/2:y=(h-text_h)/2+72:enable='lt(t,3.5)'"
    # 片尾 3 秒：留给「未完待续」，播完倒计时那段有东西可看
    f="$f,drawtext=fontfile=$FONT:text='未完待续':fontsize=44:fontcolor=white:x=(w-text_w)/2:y=h*0.62:box=1:boxcolor=black@0.35:boxborderw=20:enable='gt(t,$((CLIP_SECS - 3)))'"
    # 不做右上角角标：播放页顶部有剧名与「未成年人提示」浮层，视频内的角标会叠在一起；
    # 品牌信息片头已经给过一次，底部还有剧名与集号，够了。
  fi
  f="$f,fade=t=in:st=0:d=0.8,fade=t=out:st=$((CLIP_SECS - 1)):d=1,format=yuv420p[v]"
  ffmpeg -hide_banner -loglevel error -y \
    -loop 1 -t "$CLIP_SECS" -i "$cover" \
    -f lavfi -t "$CLIP_SECS" -i anullsrc=r=44100:cl=stereo \
    -filter_complex "$f" -map "[v]" -map 1:a \
    -c:v libx264 -preset veryfast -crf "$CLIP_CRF" -pix_fmt yuv420p -c:a aac -b:a 64k -shortest "$out" \
    || make_bars "$out"
}

TOKEN="$(curl -s -X POST "$BASE/api/v1/admin/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"$ADMIN_USER\",\"password\":\"$ADMIN_PWD\"}" \
  | python3 -c 'import sys,json;d=json.load(sys.stdin);print(d.get("data",{}).get("token",""))')"
[[ -n "$TOKEN" ]] || die "后台登录失败，检查 $ADMIN_USER / 密码与后端是否在跑"

json_get() { # json_get <json> <python 表达式，d 为根对象>
  python3 -c "import sys,json;d=json.loads(sys.argv[1]);print($2)" "$1"
}

probe="$(curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/v1/admin/dramas/9301")"
[[ "$(json_get "$probe" 'd.get("code")')" == "0" ]] || die "后台剧详情读不到，先确认演示数据已灌（scripts/seed_demo.sql）"

echo "== 生成样片并登记转码 =="
IFS=',' read -r -a DRAMAS <<< "$DRAMA_IDS"
QUEUED=""

for d in "${DRAMAS[@]}"; do
  detail="$(curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/v1/admin/dramas/$d")"
  code="$(json_get "$detail" 'd.get("code")')"
  if [[ "$code" != "0" ]]; then
    red "  剧 $d 读不到，跳过"; FAIL=$((FAIL + 1)); continue
  fi
  if [[ "$EPISODE_NOS" == "all" ]]; then
    eps_this="$(python3 -c 'import sys,json;d=json.loads(sys.argv[1]);print(" ".join(str(x["no"]) for x in d["data"]["episodes"]))' "$detail")"
  else
    eps_this="$(printf '%s' "$EPISODE_NOS" | tr ',' ' ')"
  fi
  for e in $eps_this; do
    epId="$(json_get "$detail" "next((x['id'] for x in d['data']['episodes'] if x['no']==$e), 0)")"
    if [[ "$epId" == "0" || -z "$epId" ]]; then
      printf "  · %s 第 %s 集不存在，跳过\n" "$d" "$e"
      continue
    fi
    title="$(json_get "$detail" 'd["data"].get("title","")')"
    CLIP="$TMP/${d}-${e}.mp4"
    make_clip "$d" "$e" "$title" "$CLIP"
    ticket="$(curl -s -X POST "$BASE/api/v1/admin/episodes/$epId/upload-ticket" \
      -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
      -d '{"contentType":"video/mp4","ext":"mp4"}')"
    url="$(json_get "$ticket" 'd["data"]["uploadUrl"]' 2>/dev/null)"
    key="$(json_get "$ticket" 'd["data"]["key"]' 2>/dev/null)"
    if [[ -z "$url" || -z "$key" || "$url" == "None" ]]; then
      red "  ✗ ${d} 第 ${e} 集取上传票据失败"; FAIL=$((FAIL + 1)); continue
    fi
    putCode="$(curl -s -o /dev/null -w '%{http_code}' -X PUT \
      -H 'Content-Type: video/mp4' --data-binary "@$CLIP" "$url")"
    if [[ "$putCode" != "200" ]]; then
      red "  ✗ ${d} 第 ${e} 集上传失败（HTTP ${putCode}）"; FAIL=$((FAIL + 1)); continue
    fi
    up="$(curl -s -X POST "$BASE/api/v1/admin/episodes/$epId/uploaded" \
      -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
      -d "{\"key\":\"$key\"}")"
    taskId="$(json_get "$up" 'd.get("data",{}).get("taskId",0)')"
    if [[ "$taskId" == "0" || -z "$taskId" ]]; then
      red "  ✗ ${d} 第 ${e} 集登记转码失败：$up"; FAIL=$((FAIL + 1)); continue
    fi
    green "  ✓ ${d} 第 ${e} 集已入队（task ${taskId}）"
    QUEUED="${QUEUED}${d}:${e} "
  done
done

[[ -n "$QUEUED" ]] || die "没有任务入队，退出"

echo "== 等 Worker 转码（最多 ${WAIT_SECS}s）=="
deadline=$(( $(date +%s) + WAIT_SECS ))
while :; do
  pending=0
  for pair in $QUEUED; do
    d="${pair%%:*}"
    e="${pair##*:}"
    snap="$(curl -s -H "Authorization: Bearer $TOKEN" "$BASE/api/v1/admin/dramas/$d")"
    st="$(json_get "$snap" "next((x['status'] for x in d['data']['episodes'] if x['no']==$e), -1)" 2>/dev/null)"
    # 1=就绪，其余（0 待转码 / 2 失败 / 3 下线）都算未就绪
    [[ "$st" == "1" ]] || pending=$((pending + 1))
  done
  [[ "$pending" == "0" ]] && break
  if (( $(date +%s) >= deadline )); then
    red "超时：还有 ${pending} 集未就绪，看后端日志 /tmp/yc-server.log 里的 transcode 记录"
    exit 1
  fi
  sleep 5
done

for pair in $QUEUED; do PASS=$((PASS + 1)); done
green "全部就绪：${PASS} 集已可播放（失败 ${FAIL}）"
echo "打开 http://localhost:5173/ 验收；付费集解锁后应直接进播放器。"