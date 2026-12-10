<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import type HlsType from 'hls.js'
import { getDrama } from '../api/content'
import { ApiError } from '../api/http'
import { fetchPlayInfo } from '../api/play'
import { reportProgress } from '../api/playback'
import type { DramaDetail } from '../api/types'
import { useAuthStore } from '../stores/auth'

const props = defineProps<{ dramaId: string; episodeNo: string }>()
const router = useRouter()
const auth = useAuthStore()

const video = ref<HTMLVideoElement | null>(null)
const drama = ref<DramaDetail | null>(null)
const message = ref('正在获取播放地址…')
const levels = ref<string[]>([])
const currentLevel = ref(-1)
/** none=正常，login=需登录，locked=需解锁，error=其它错误 */
const state = ref<'loading' | 'none' | 'login' | 'locked' | 'error'>('loading')
const coinPrice = ref(0)

const dramaId = computed(() => Number(props.dramaId))
const episodeNo = computed(() => Number(props.episodeNo))

let hls: HlsType | null = null
let lastRefreshAt = 0
let lastReportAt = 0

/** 上报进度：登录才报，服务端只前进不后退，所以多报几次也无害。 */
function report(positionSec: number, durationSec: number) {
  if (!auth.loggedIn || !durationSec) return
  lastReportAt = Date.now()
  void auth
    .withAuth((token) =>
      reportProgress(token, {
        dramaId: dramaId.value,
        episodeNo: episodeNo.value,
        positionSec: Math.floor(positionSec),
        durationSec: Math.floor(durationSec)
      })
    )
    .catch(() => undefined)
}

function onTimeUpdate() {
  const el = video.value
  if (!el || state.value !== 'none') return
  // 每 10 秒一次，够用且不打扰后端
  if (Date.now() - lastReportAt < 10_000) return
  report(el.currentTime, el.duration)
}

function reportNow() {
  const el = video.value
  if (!el || state.value !== 'none') return
  report(el.currentTime, el.duration)
}

const episodeNos = computed(() => drama.value?.episodes.map((e) => e.no) ?? [])
const currentIndex = computed(() => episodeNos.value.indexOf(episodeNo.value))
const prevNo = computed(() => (currentIndex.value > 0 ? episodeNos.value[currentIndex.value - 1] : null))
const nextNo = computed(() => {
  const list = episodeNos.value
  if (currentIndex.value < 0 || currentIndex.value >= list.length - 1) return null
  return list[currentIndex.value + 1]
})
const backdropStyle = computed(() => {
  const cover = drama.value?.coverUrl || `/covers/${dramaId.value}.jpg`
  return { backgroundImage: `url("${cover}")` }
})

const currentEpisode = computed(() =>
  drama.value?.episodes.find((e) => e.no === episodeNo.value) ?? null
)

function destroyHls() {
  hls?.destroy()
  hls = null
}

async function loadDrama() {
  try {
    drama.value = await getDrama(dramaId.value)
  } catch {
    drama.value = null
  }
}

/** 凭证只有 10 分钟，失效后重新签一次并从当前位置接着播。 */
async function reload(reason: string) {
  const now = Date.now()
  if (now - lastRefreshAt < 3000) {
    message.value = `${reason}，稍后再试`
    return
  }
  lastRefreshAt = now
  const position = video.value?.currentTime ?? 0
  destroyHls()
  await start(position)
}

async function start(resumeAt = 0) {
  const el = video.value
  if (!el) return
  state.value = 'loading'
  message.value = '正在获取播放地址…'
  try {
    const info = await auth.withAuth((token) =>
      fetchPlayInfo(dramaId.value, episodeNo.value, token)
    )
    if (info.locked) {
      state.value = 'locked'
      coinPrice.value = info.coinPrice
      message.value = ''
      return
    }
    if (!info.masterUrl) {
      state.value = 'error'
      message.value = '播放地址为空'
      return
    }

    levels.value = info.profiles
    state.value = 'none'

    const { default: Hls } = await import('hls.js')

    if (Hls.isSupported()) {
      hls = new Hls({ lowLatencyMode: false, maxBufferLength: 20 })
      hls.loadSource(info.masterUrl)
      hls.attachMedia(el)
      hls.on(Hls.Events.ERROR, (_event, data) => {
        if (!data.fatal) return
        if (data.response?.code === 403) {
          void reload('播放凭证已过期')
        } else {
          state.value = 'error'
          message.value = `播放出错：${data.details}`
        }
      })
      hls.on(Hls.Events.MANIFEST_PARSED, () => {
        message.value = ''
        const seekTo = resumeAt > 0 ? resumeAt : (info.resumeAt ?? 0)
        if (seekTo > 0) el.currentTime = seekTo
        void el.play().catch(() => {
          message.value = '已就绪，点播放开始'
        })
      })
    } else if (el.canPlayType('application/vnd.apple.mpegurl')) {
      el.src = info.masterUrl
      message.value = ''
    } else {
      state.value = 'error'
      message.value = '当前浏览器不支持 HLS 播放'
    }
  } catch (e) {
    if (e instanceof ApiError) {
      if (e.httpStatus === 401) {
        state.value = 'login'
        message.value = ''
        return
      }
      if (e.code === 50001) {
        state.value = 'error'
        message.value = '这一集还在转码，稍后再来'
        return
      }
      if (e.code === 30003 || e.code === 30004) {
        state.value = 'error'
        message.value = '这一集不可观看'
        return
      }
      state.value = 'error'
      message.value = e.message
      return
    }
    state.value = 'error'
    message.value = '播放地址获取失败'
  }
}

function switchLevel(index: number) {
  if (!hls) return
  currentLevel.value = index
  hls.currentLevel = index
}

function goEpisode(no: number | null) {
  if (no === null) return
  destroyHls()
  void router.push(`/play/${dramaId.value}/${no}`)
}

function goLogin() {
  void router.push({ path: '/login', query: { redirect: `/play/${dramaId.value}/${episodeNo.value}` } })
}

function goDetail() {
  void router.push(`/drama/${dramaId.value}`)
}

// 同一个组件实例在 /play/:dramaId/:episodeNo 之间切换时不会重新挂载，
// 换集必须显式重置播放器与集列表，否则还停在上一条流上。
watch([dramaId, episodeNo], async () => {
  reportNow()
  destroyHls()
  levels.value = []
  currentLevel.value = -1
  await loadDrama()
  await start()
})

onMounted(async () => {
  await loadDrama()
  await start()
})

onBeforeUnmount(() => {
  reportNow()
  destroyHls()
})
</script>

<template>
  <main class="play">
    <header class="bar">
      <button class="icon" aria-label="返回" @click="goDetail">
        <svg viewBox="0 0 24 24"><path d="M15 5 8 12l7 7" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      </button>
      <div class="titles">
        <p class="drama">{{ drama?.title ?? '易宸短剧' }}</p>
        <p class="ep">
          第 {{ episodeNo }} 集<template v-if="currentEpisode?.title"> · {{ currentEpisode.title }}</template>
        </p>
      </div>
    </header>

    <div class="stage">
      <div class="backdrop" :style="backdropStyle"></div>
      <video
        v-show="state === 'none' || state === 'loading'"
        ref="video"
        playsinline
        controls
        preload="metadata"
        @playing="message = ''"
        @timeupdate="onTimeUpdate"
        @pause="reportNow"
        @ended="reportNow"
      ></video>

      <div v-if="state === 'login'" class="glass">
        <div class="glass-icon">🔒</div>
        <p class="glass-title">登录后可观看本集</p>
        <p class="glass-tip">登录后记录观看进度，换设备也能接着看</p>
        <button class="btn btn-primary" @click="goLogin">手机号登录</button>
      </div>

      <div v-else-if="state === 'locked'" class="glass">
        <div class="glass-icon">🎟️</div>
        <p class="glass-title">本集需 {{ coinPrice }} 金币解锁</p>
        <p class="glass-tip">金币与支付在 P4 上线，先看免费集</p>
        <button class="btn btn-ghost" @click="goDetail">回详情看看</button>
      </div>

      <div v-else-if="state === 'error'" class="glass">
        <div class="glass-icon">⚠️</div>
        <p class="glass-title">{{ message }}</p>
        <button class="btn btn-ghost" @click="goDetail">回详情页</button>
      </div>

      <p v-else-if="message && state === 'loading'" class="loading-text">{{ message }}</p>

      <div v-if="levels.length && state === 'none'" class="levels">
        <button :class="{ active: currentLevel === -1 }" @click="switchLevel(-1)">自动</button>
        <button
          v-for="(p, i) in levels"
          :key="p"
          :class="{ active: currentLevel === i }"
          @click="switchLevel(i)"
        >
          {{ p }}
        </button>
      </div>
    </div>

    <footer class="sheet">
      <div class="row">
        <div class="now">
          <p class="now-title">{{ drama?.title }}</p>
          <p class="now-sub">第 {{ episodeNo }} 集 · 正在播放</p>
        </div>
        <button class="detail-link" @click="goDetail">选集</button>
      </div>

      <div class="eps">
        <button
          v-for="no in episodeNos"
          :key="no"
          class="ep"
          :class="{ on: no === episodeNo }"
          @click="goEpisode(no)"
        >
          {{ no }}
        </button>
      </div>

      <div class="nav">
        <button class="btn btn-ghost half" :disabled="prevNo === null" @click="goEpisode(prevNo)">
          上一集
        </button>
        <button class="btn btn-ghost half" :disabled="nextNo === null" @click="goEpisode(nextNo)">
          下一集
        </button>
      </div>
    </footer>
  </main>
</template>

<style scoped>
.play {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: #000;
}

.bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
}

.icon {
  width: 34px;
  height: 34px;
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid var(--line);
}

.icon svg {
  width: 18px;
  height: 18px;
}

.titles {
  flex: 1;
  min-width: 0;
}

.drama {
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ep {
  margin-top: 2px;
  font-size: 11px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.stage {
  position: relative;
  width: 100%;
  aspect-ratio: 9 / 16;
  max-height: 66vh;
  background: #000;
  display: flex;
  align-items: center;
  justify-content: center;
}

.backdrop {
  position: absolute;
  inset: -20px;
  background-size: cover;
  background-position: center 30%;
  filter: blur(26px) brightness(0.42) saturate(1.1);
  opacity: 0.9;
}

.stage video {
  width: 100%;
  height: 100%;
  object-fit: contain;
  background: #000;
}

.glass {
  position: absolute;
  inset: 0;
  margin: auto;
  width: 82%;
  height: fit-content;
  padding: 26px 20px;
  border-radius: var(--radius-l);
  text-align: center;
  background: rgba(22, 22, 27, 0.86);
  border: 1px solid var(--line);
  backdrop-filter: blur(20px);
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.6);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.glass-icon {
  font-size: 26px;
}

.glass-title {
  font-size: 16px;
  font-weight: 700;
}

.glass-tip {
  font-size: 12px;
  color: var(--muted);
  line-height: 1.6;
  margin-bottom: 8px;
}

.loading-text {
  position: absolute;
  bottom: 18px;
  font-size: 12px;
  color: var(--muted);
}

.levels {
  position: absolute;
  right: 12px;
  bottom: 12px;
  display: flex;
  gap: 6px;
  padding: 4px;
  border-radius: 999px;
  background: rgba(0, 0, 0, 0.5);
  backdrop-filter: blur(8px);
}

.levels button {
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 11px;
  color: var(--text-2);
}

.levels button.active {
  background: #fff;
  color: #000;
  font-weight: 600;
}

.sheet {
  flex: 1;
  margin-top: -14px;
  padding: 18px 16px calc(18px + var(--safe-bottom));
  border-radius: 22px 22px 0 0;
  background: var(--bg);
  border-top: 1px solid var(--line);
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.now-title {
  font-size: 15px;
  font-weight: 700;
}

.now-sub {
  margin-top: 3px;
  font-size: 11px;
  color: var(--muted);
}

.detail-link {
  flex: 0 0 auto;
  padding: 7px 14px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--text-2);
  background: var(--surface);
  border: 1px solid var(--line);
}

.eps {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  margin: 16px 0;
  padding-bottom: 2px;
  scrollbar-width: none;
}

.ep {
  flex: 0 0 auto;
  width: 44px;
  height: 44px;
  border-radius: 10px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-2);
  background: var(--surface);
  border: 1px solid var(--line);
}

.ep.on {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
}

.nav {
  display: flex;
  gap: 10px;
}

.half {
  flex: 1;
  height: 42px;
  font-size: 14px;
}
</style>