<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { getDrama, getRelatedDramas } from '../api/content'
import { ApiError } from '../api/http'
import { trackEvent } from '../api/events'
import { fetchPlayInfo } from '../api/play'
import { reportProgress } from '../api/playback'
import { fetchAccount, unlockEpisode } from '../api/wallet'
import { toggleFavorite } from '../api/favorite'
import type { DramaBrief, DramaDetail } from '../api/types'
import { useAuthStore } from '../stores/auth'
import { useEpisodePlayer } from '../composables/useEpisodePlayer'
import { resumeSeekAt, useProgressReporter, type ProgressPayload } from '../composables/useProgressReporter'
import { useUnlock } from '../composables/useUnlock'
import { useFavoriteToggle } from '../composables/useFavoriteToggle'
import { useAutoplayCountdown } from '../composables/useAutoplayCountdown'
import { seekSeconds } from '../utils/seek'
import { copyText } from '../utils/clipboard'
import EpisodeSheet from '../components/EpisodeSheet.vue'
import PosterCover from '../components/PosterCover.vue'

const props = defineProps<{ dramaId: string; episodeNo: string }>()
const router = useRouter()
const auth = useAuthStore()

const video = ref<HTMLVideoElement | null>(null)
const drama = ref<DramaDetail | null>(null)
const currentNo = ref(Number(props.episodeNo))
const entryNo = Number(props.episodeNo)

const state = ref<'loading' | 'none' | 'login' | 'locked' | 'error' | 'finished'>('loading')
const message = ref('正在获取播放地址…')
const coinPrice = ref(0)
const profiles = ref<string[]>([])
const playing = ref(false)
const muted = ref(true)
const speed = ref(readNumber('yc.speed', 1))
const autoplay = ref(readFlag('yc.autoplay', true))
const sheetOpen = ref(false)
const related = ref<DramaBrief[]>([])
const progress = ref(0)
const positionSec = ref(0)
const durationSec = ref(0)
const rateHint = ref('')
const dragging = ref(false)
const dragSec = ref(0)

const unlock = useUnlock({
  unlock: (dramaId, no) => auth.withAuth((token) => unlockEpisode(token, dramaId, no)),
  onLogin: () => goLogin()
})

const fav = useFavoriteToggle(false, {
  toggle: (id, favorite) => auth.withAuth((token) => toggleFavorite(token, id, favorite)),
  isLoggedIn: () => auth.loggedIn,
  requireLogin: () => goLogin()
})

const countdown = useAutoplayCountdown({
  onFire: () => {
    const n = nextNo.value
    if (n !== null) void goTo(n)
  }
})

const speedSteps = [0.75, 1, 1.25, 1.5, 2]
let resumePending = true
let lastRefreshAt = 0

function readFlag(key: string, fallback: boolean) {
  const raw = localStorage.getItem(key)
  return raw === null ? fallback : raw === '1'
}

function readNumber(key: string, fallback: number) {
  const raw = localStorage.getItem(key)
  const n = raw === null ? Number.NaN : Number(raw)
  return Number.isFinite(n) && n > 0 ? n : fallback
}

const reporter = useProgressReporter({
  // 未登录不发；token 过期由 withAuth 自动刷新后重放
  send: (payload: ProgressPayload) =>
    auth.loggedIn ? auth.withAuth((token) => reportProgress(token, payload)) : undefined
})

const player = useEpisodePlayer(video, {
  onExpired: () => {
    void reload('播放凭证已过期')
  },
  onError: (detail) => {
    state.value = 'error'
    message.value = detail
  }
})

const dramaId = computed(() => Number(props.dramaId))
const episodes = computed(() => drama.value?.episodes ?? [])
const currentIndex = computed(() => episodes.value.findIndex((e) => e.no === currentNo.value))
const currentEpisode = computed(() => episodes.value.find((e) => e.no === currentNo.value) ?? null)
const totalEpisodes = computed(() => drama.value?.totalEpisodes ?? episodes.value.length)
const prevNo = computed(() =>
  currentIndex.value > 0 ? episodes.value[currentIndex.value - 1].no : null
)
const nextNo = computed(() =>
  currentIndex.value >= 0 && currentIndex.value < episodes.value.length - 1
    ? episodes.value[currentIndex.value + 1].no
    : null
)
/** 上架的集数够不够整部剧：不够就是还在更新 */
const isComplete = computed(() => episodes.value.length >= totalEpisodes.value && totalEpisodes.value > 0)
const level = computed(() => player.currentLevel.value)
const activeLevel = computed(() => player.activeLevel.value)
const backdropStyle = computed(() => ({
  backgroundImage: `url("${drama.value?.coverUrl || `/covers/${dramaId.value}.jpg`}")`
}))
const timeText = computed(() => `${fmt(positionSec.value)} / ${fmt(durationSec.value)}`)
/** 错误态的小字：传给播放器的原始原因，去掉与标题重复的「播放出错：」前缀 */
const errorDetail = computed(() => message.value.replace(/^播放出错[：:]\s*/, ''))

function fmt(sec: number) {
  const total = Math.max(0, Math.floor(sec))
  const m = Math.floor(total / 60)
  const s = total % 60
  return `${m}:${String(s).padStart(2, '0')}`
}

async function loadDrama() {
  try {
    const detail = await auth.withAuth((token) => getDrama(dramaId.value, token))
    drama.value = detail
    fav.sync(detail.favorited === true)
  } catch {
    drama.value = null
  }
}

/** 打开某一集：同一个窗口换内容，不重挂组件 */
async function open(no: number, startAt?: number) {
  state.value = 'loading'
  message.value = '正在获取播放地址…'
  coinPrice.value = 0
  profiles.value = []
  try {
    const info = await auth.withAuth((token) => fetchPlayInfo(dramaId.value, no, token))

    if (info.locked) {
      state.value = 'locked'
      coinPrice.value = info.coinPrice
      trackEvent('paywall_show', { dramaId: dramaId.value, episodeNo: no, page: 'play' })
      playing.value = false
      void loadBalance()
      return
    }
    if (!info.masterUrl) {
      state.value = 'error'
      message.value = '播放地址为空'
      return
    }

    profiles.value = info.profiles ?? []

    const resume = resumeSeekAt({
      explicitStart: startAt,
      resumePending,
      currentNo: no,
      entryNo,
      resumeAt: info.resumeAt
    })
    const seek = resume.seek
    resumePending = resume.resumePending

    const ok = await player.load(info.masterUrl, seek, profiles.value)
    if (!ok) return

    const el = video.value
    if (el) el.muted = muted.value
    player.setRate(speed.value)
    state.value = 'none'
    message.value = ''
    await play()
  } catch (e) {
    mapError(e)
  }
}

/** 本剧第一个付费集：它是真正的转化点，只有它配说「免费已看完」 */
const firstPaidNo = computed(() => {
  const list = drama.value?.episodes ?? []
  const first = list.find((e) => !e.free)
  return first ? first.no : null
})

/** 解锁卡片顶部：让从首页/推荐进来的人先知道「这是哪一部、看到第几集」 */
const lockedKicker = computed(() => {
  const where = `第 ${currentNo.value} 集 / 共 ${totalEpisodes.value} 集`
  return drama.value?.title ? `${drama.value.title} · ${where}` : where
})

const lockedTip = computed(() =>
  firstPaidNo.value !== null && firstPaidNo.value === currentNo.value
    ? `前 ${currentNo.value - 1} 集免费已看完 · 解锁后永久可看`
    : '解锁后永久可看'
)

/** 还没点确认就能看出钱不够，省一次无效点击 */
const shortOfBalance = computed(
  () => unlock.balance.value !== null && unlock.balance.value < coinPrice.value
)

function mapError(e: unknown) {
  if (e instanceof ApiError) {
    if (e.httpStatus === 401) {
      state.value = 'login'
      message.value = ''
      return
    }
    if (e.code === 50001) {
      state.value = 'error'
      message.value = `第 ${currentNo.value} 集还在转码，稍后再来`
      return
    }
    if (e.code === 30003 || e.code === 30004) {
      state.value = 'error'
      message.value = `第 ${currentNo.value} 集暂不可观看`
      return
    }
    state.value = 'error'
    message.value = e.message
    return
  }
  state.value = 'error'
  message.value = '播放地址获取失败'
}

async function loadBalance() {
  if (!auth.loggedIn) {
    unlock.syncBalance(null)
    return
  }
  try {
    const account = await auth.withAuth((token) => fetchAccount(token))
    unlock.syncBalance(account.balance)
  } catch {
    unlock.syncBalance(null)
  }
}

/** 点解锁：先埋点再弹确认框，点击行为本身不改变解锁逻辑 */
function askUnlock() {
  trackEvent('unlock_click', { dramaId: dramaId.value, episodeNo: currentNo.value, page: 'play' })
  void unlock.ask(coinPrice.value)
}

/** 确认解锁 → 刷新余额 → 同一窗口直接开播 */
async function confirmUnlock() {
  const ok = await unlock.confirm(dramaId.value, currentNo.value)
  if (!ok) return
  const target = drama.value?.episodes.find((e) => e.no === currentNo.value)
  if (target) target.locked = false
  await open(currentNo.value)
}

function goWallet() {
  trackEvent('recharge_click', { dramaId: dramaId.value, episodeNo: currentNo.value, page: 'play' })
  unlock.cancel()
  void router.push('/wallet')
}

async function play() {
  const el = video.value
  if (!el) return
  try {
    await el.play()
    playing.value = true
  } catch {
    playing.value = false
    message.value = '已就绪，点一下开始'
  }
}

/** 凭证 10 分钟过期，重签一次并从当前位置接着播 */
async function reload(reason: string) {
  const now = Date.now()
  if (now - lastRefreshAt < 3000) {
    message.value = `${reason}，稍后再试`
    return
  }
  lastRefreshAt = now
  const position = video.value?.currentTime ?? 0
  await open(currentNo.value, position)
}

async function goTo(no: number) {
  if (no === currentNo.value) return
  reportNow()
  reporter.reset()
  player.destroy()
  currentNo.value = no
  sheetOpen.value = false
  progress.value = 0
  positionSec.value = 0
  durationSec.value = 0
  rateHint.value = ''
  countdown.cancel()
  dragging.value = false
  dragSec.value = 0
  void router.replace({
    name: 'play',
    params: { dramaId: String(dramaId.value), episodeNo: String(no) }
  })
  await open(no, 0)
}

function flash(text: string) {
  rateHint.value = text
  window.setTimeout(() => (rateHint.value = ''), 1200)
}

function gotoNext() {
  const n = nextNo.value
  if (n === null) {
    flash('已经是最后一集')
    return
  }
  void goTo(n)
}

function gotoPrev() {
  const n = prevNo.value
  if (n === null) {
    flash('已经是第一集')
    return
  }
  void goTo(n)
}

function togglePlay() {
  const el = video.value
  if (!el || state.value !== 'none') return
  if (el.paused) {
    void play()
  } else {
    el.pause()
    playing.value = false
  }
}

/** 进度条拖动：按下记位置，移动只预览，松手才真正 seek */
function onBarDown(e: PointerEvent) {
  const el = video.value
  if (!el || !el.duration) return
  countdown.cancel()
  const bar = e.currentTarget as HTMLElement
  bar.setPointerCapture?.(e.pointerId)
  dragging.value = true
  dragSec.value = seekSeconds(bar.getBoundingClientRect(), e.clientX, el.duration)
}

function onBarMove(e: PointerEvent) {
  if (!dragging.value) return
  const el = video.value
  if (!el || !el.duration) return
  const bar = e.currentTarget as HTMLElement
  dragSec.value = seekSeconds(bar.getBoundingClientRect(), e.clientX, el.duration)
}

function onBarUp(e: PointerEvent) {
  if (!dragging.value) return
  dragging.value = false
  const el = video.value
  if (!el || !el.duration) return
  const bar = e.currentTarget as HTMLElement
  const target = seekSeconds(bar.getBoundingClientRect(), e.clientX, el.duration)
  el.currentTime = target
  positionSec.value = target
  progress.value = target / el.duration
  dragSec.value = target
}

function onTimeUpdate() {
  const el = video.value
  if (!el) return
  positionSec.value = el.currentTime
  durationSec.value = el.duration || 0
  progress.value = el.duration ? el.currentTime / el.duration : 0
  if (state.value !== 'none') return
  reporter.tick(makePayload(el.currentTime, el.duration))
}

/** 下一集是哪一集：倒计时文案要用它的付费信息 */
const nextEpisode = computed(() => {
  const n = nextNo.value
  if (n === null) return null
  return drama.value?.episodes.find((e) => e.no === n) ?? null
})

/**
 * 下一集要花金币才能看。未登录时 locked 只代表「先登录」，
 * 不能跟付费混为一谈，所以这里必须已登录才成立。
 */
const nextNeedsUnlock = computed(() => {
  const ep = nextEpisode.value
  return !!ep && auth.loggedIn && !ep.free && ep.locked
})

function onEnded() {
  const el = video.value
  playing.value = false
  if (el && el.duration) reporter.flush(makePayload(el.duration, el.duration))
  const n = nextNo.value
  // 最后一集播完就是「看完了」，跟自动连播开不开无关：
  // 原来这里先判 autoplay，关掉连播的人播完直接卡在最后一帧（P9-02 D-01）
  if (n === null) {
    state.value = 'finished'
    void loadRelated()
    return
  }
  if (!autoplay.value) return
  countdown.start()
}

/** 播完才拉推荐：一次播放只有一次真正看完，中间集不预取（P9-02 D-03） */
async function loadRelated() {
  related.value = []
  try {
    related.value = await getRelatedDramas(dramaId.value)
  } catch {
    related.value = []
  }
}

function goDrama(id: number) {
  if (id === dramaId.value) return
  void router.push(`/drama/${id}`)
}

/** 倒计时里点「立即播放」 */
function playNextNow() {
  const n = nextNo.value
  countdown.cancel()
  if (n !== null) void goTo(n)
}

async function toggleFav() {
  await fav.toggle(dramaId.value)
  if (fav.hint.value) window.setTimeout(() => fav.clearHint(), 2400)
}

/** H5 没有分享面板，复制当前集链接就是最短路径；失败就把链接显示出来 */
async function share() {
  const url = `${location.origin}/play/${dramaId.value}/${currentNo.value}`
  const ok = await copyText(url)
  flash(ok ? '链接已复制' : '复制失败，可手动复制地址')
}

function makePayload(position: number, total: number): ProgressPayload {
  return {
    dramaId: dramaId.value,
    episodeNo: currentNo.value,
    positionSec: position,
    durationSec: total
  }
}

/** 暂停、换集、离开页面时的补报：无视 10 秒节流 */
function reportNow() {
  const el = video.value
  if (!el || state.value !== 'none' || !el.duration) return
  reporter.flush(makePayload(el.currentTime, el.duration))
}

function setSpeed(value: number) {
  speed.value = value
  localStorage.setItem('yc.speed', String(value))
  player.setRate(value)
}

function cycleSpeed() {
  const i = speedSteps.findIndex((s) => Math.abs(s - speed.value) < 0.01)
  setSpeed(speedSteps[(i + 1) % speedSteps.length])
}

function setAutoplay(value: boolean) {
  autoplay.value = value
  localStorage.setItem('yc.autoplay', value ? '1' : '0')
}

function toggleMute() {
  muted.value = !muted.value
  if (video.value) video.value.muted = muted.value
}

function goDetail() {
  void router.push(`/drama/${dramaId.value}`)
}

function goLogin() {
  void router.push({
    path: '/login',
    query: { redirect: `/play/${dramaId.value}/${currentNo.value}` }
  })
}

let touchStartY = 0
let touchStartAt = 0
let longPressTimer: number | undefined
let tempRated = false

function onTouchStart(e: TouchEvent) {
  touchStartY = e.touches[0].clientY
  touchStartAt = Date.now()
  tempRated = false
  longPressTimer = window.setTimeout(() => {
    tempRated = true
    player.setRate(2)
    rateHint.value = '2× 快进中'
  }, 350)
}

function onTouchCancel() {
  if (longPressTimer) {
    clearTimeout(longPressTimer)
    longPressTimer = undefined
  }
  if (tempRated) {
    tempRated = false
    player.setRate(speed.value)
    rateHint.value = ''
  }
}

function onTouchEnd(e: TouchEvent) {
  if (longPressTimer) {
    clearTimeout(longPressTimer)
    longPressTimer = undefined
  }
  if (tempRated) {
    tempRated = false
    player.setRate(speed.value)
    rateHint.value = ''
    return
  }
  const dy = e.changedTouches[0].clientY - touchStartY
  const dt = Date.now() - touchStartAt
  if (dt > 700) return
  if (dy < -50) {
    gotoNext()
    return
  }
  if (dy > 50) {
    gotoPrev()
    return
  }
  if (Math.abs(dy) < 12) togglePlay()
}

function onKey(e: KeyboardEvent) {
  if (e.key === 'ArrowDown') {
    e.preventDefault()
    gotoNext()
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    gotoPrev()
  } else if (e.key === ' ') {
    e.preventDefault()
    togglePlay()
  } else if (e.key === 'Escape') {
    goDetail()
  }
}

// 外部导航（深链、返回、分享）改集号；自己 replace 时 currentNo 已同步，这里幂等跳过
watch(
  () => props.episodeNo,
  (value) => {
    const n = Number(value)
    if (!n || n === currentNo.value) return
    reportNow()
    reporter.reset()
    player.destroy()
    currentNo.value = n
    void open(n, 0)
  }
)

onMounted(async () => {
  window.addEventListener('keydown', onKey)
  await loadDrama()
  await open(currentNo.value)
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKey)
  reportNow()
  player.destroy()
})
</script>

<template>
  <main class="play">
    <div class="col">
      <div class="backdrop" :style="backdropStyle"></div>

      <video
        ref="video"
        class="stage"
        playsinline
        preload="metadata"
        @play="playing = true"
        @pause="playing = false; reportNow()"
        @timeupdate="onTimeUpdate"
        @ended="onEnded"
        @click="togglePlay"
        @touchstart="onTouchStart"
        @touchend="onTouchEnd"
        @touchcancel="onTouchCancel"
      ></video>

      <div class="scrim top"></div>
      <div class="scrim bottom"></div>

      <p class="minor">未成年人请在监护人指导下观看</p>

      <header class="bar">
        <button class="icon" aria-label="返回" @click="goDetail">
          <svg viewBox="0 0 24 24">
            <path
              d="M15 5 8 12l7 7"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </button>
        <div class="titles">
          <p class="drama">{{ drama?.title ?? '易宸短剧' }}</p>
          <p class="ep">
            第 {{ currentNo }} 集<template v-if="currentEpisode?.title">
              · {{ currentEpisode.title }}
</template>
          </p>
        </div>
        <button class="icon" :aria-label="muted ? '取消静音' : '静音'" @click="toggleMute">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
            <path d="M4 9.6h3.1L11.8 5.7v12.6L7.1 14.4H4z" />
            <template v-if="muted">
              <path d="M15.6 9.6l4.6 4.8M20.2 9.6l-4.6 4.8" />
            </template>
            <template v-else>
              <path d="M15.4 9.4a3.9 3.9 0 0 1 0 5.2" />
              <path d="M18 6.8a7.4 7.4 0 0 1 0 10.4" />
            </template>
          </svg>
        </button>
      </header>

      <div v-if="state === 'loading'" class="center">
        <span class="spinner"></span>
      </div>

      <button
        v-else-if="state === 'none' && !playing"
        class="play-hint"
        aria-label="播放"
        @click="togglePlay"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M9 6.6v10.8L18 12z" fill="currentColor" />
        </svg>
      </button>

      <div v-if="state === 'login'" class="glass">
        <div class="glass-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6">
            <rect x="4.5" y="10.5" width="15" height="10" rx="2.5" />
            <path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" />
          </svg>
        </div>
        <p class="glass-title">登录后可观看本集</p>
        <p class="glass-tip">登录后记录观看进度，换设备也能接着看</p>
        <button class="btn btn-primary" @click="goLogin">手机号登录</button>
      </div>

      <div v-else-if="state === 'locked'" class="glass">
        <div class="glass-icon gold">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6">
            <circle cx="12" cy="12" r="8" />
            <path d="M12 8.2v7.6M9.4 10.4h3.4a1.8 1.8 0 0 1 0 3.6H9.4" />
          </svg>
        </div>
        <p class="glass-kicker">{{ lockedKicker }}</p>
        <p class="glass-title">本集需 {{ coinPrice }} 金币解锁</p>
        <p class="glass-tip">{{ lockedTip }}</p>
        <p class="glass-balance">
          余额 {{ unlock.balance.value ?? '—' }} 金币
          <button v-if="shortOfBalance" class="balance-link" @click="goWallet">去充值</button>
        </p>
        <div class="glass-actions">
          <button class="btn btn-primary" :disabled="unlock.pending.value" @click="askUnlock">
            解锁本集 · {{ coinPrice }} 金币
          </button>
          <button v-if="nextNo !== null" class="btn btn-ghost" @click="goTo(nextNo)">下一集</button>
        </div>
      </div>

      <div v-else-if="state === 'error'" class="glass error">
        <div class="glass-icon">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6">
            <path d="M12 3.6 21 19.5H3z" />
            <path d="M12 9.6v4.2M12 16.8v.01" />
          </svg>
        </div>
        <p class="glass-title">这一集暂时播不了</p>
        <p v-if="errorDetail" class="glass-detail">{{ errorDetail }}</p>
        <div class="glass-actions">
          <button v-if="episodes.length > 1" class="btn btn-ghost" @click="sheetOpen = true">看别的集</button>
          <button class="btn btn-ghost" @click="goDetail">回详情页</button>
        </div>
      </div>

      <div v-else-if="state === 'finished'" class="glass fin">
        <div class="fin-head">
          <div class="glass-icon">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6">
              <rect x="3.6" y="9.6" width="16.8" height="10.8" rx="2" />
              <path d="M3.6 9.6h16.8M8.4 9.6 6 4.8M13.2 9.6 10.8 4.8M18 9.6l-2.4-4.8" />
            </svg>
          </div>
          <div>
            <p class="glass-title">全剧终</p>
            <p class="glass-tip">共 {{ totalEpisodes }} 集，都看完了</p>
          </div>
        </div>

        <div v-if="related.length" class="fin-rel">
          <p class="fin-label">猜你喜欢</p>
          <div class="fin-row">
            <article v-for="d in related" :key="d.id" class="fin-card tap" @click="goDrama(d.id)">
              <div class="fin-cover">
                <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
                <span class="fin-badge">{{ d.totalEpisodes }} 集</span>
              </div>
              <h3>{{ d.title }}</h3>
            </article>
          </div>
        </div>

        <div class="glass-actions">
          <button class="btn btn-primary" @click="goDetail">回详情看看</button>
          <button class="btn btn-ghost" @click="goTo(episodes[0].no)">重看第一集</button>
        </div>
      </div>

      <p v-if="rateHint" class="rate-hint">{{ rateHint }}</p>
      <p v-if="fav.hint.value" class="rate-hint hint-top">{{ fav.hint.value }}</p>

      <div v-if="countdown.active.value" class="next-count">
        <p class="next-title">
          {{
            nextNeedsUnlock
              ? `第 ${nextNo} 集需 ${nextEpisode?.coinPrice} 金币解锁`
              : `即将播放第 ${nextNo} 集`
          }}
        </p>
        <p class="next-sub">
          {{ countdown.remaining.value }} 秒后{{ nextNeedsUnlock ? '进入解锁' : '自动播放' }}
        </p>
        <div class="next-actions">
          <button class="btn btn-ghost" @click="countdown.cancel()">取消</button>
          <button class="btn btn-primary" @click="playNextNow">
            {{ nextNeedsUnlock ? '去解锁' : '立即播放' }}
          </button>
        </div>
      </div>

      <div class="rail">
        <button class="rail-btn tap" @click="share">
          <span class="rail-main">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">
              <path d="M12 15.4V4.6" />
              <path d="M8.2 8.4 12 4.6l3.8 3.8" />
              <path d="M5.4 15.4v3.4h13.2v-3.4" />
            </svg>
          </span>
          <em>分享</em>
        </button>
        <button class="rail-btn tap" :class="{ on: fav.favorited.value }" @click="toggleFav">
          <span class="rail-main">
            <svg viewBox="0 0 24 24">
              <path
                v-if="fav.favorited.value"
                d="M7 4h10a1 1 0 0 1 1 1v15l-6-3.6L6 20V5a1 1 0 0 1 1-1z"
                fill="currentColor"
              />
              <path
                v-else
                d="M7 4.8h10a.8.8 0 0 1 .8.8v13.5l-5.8-3.5-5.8 3.5V5.6a.8.8 0 0 1 .8-.8z"
                fill="none"
                stroke="currentColor"
                stroke-width="1.7"
                stroke-linejoin="round"
              />
            </svg>
          </span>
          <em>{{ fav.favorited.value ? '已追' : '追剧' }}</em>
        </button>
        <button class="rail-btn tap" @click="sheetOpen = true">
          <span class="rail-main">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round">
              <path d="M5 7.5h14M5 12h14M5 16.5h9" />
            </svg>
          </span>
          <em>选集</em>
        </button>
        <button class="rail-btn tap" @click="cycleSpeed">
          <span class="rail-main rail-speed">{{ speed }}×</span>
          <em>倍速</em>
        </button>
      </div>

      <footer class="bottom">
        <p v-if="state !== 'error'" class="time">{{ timeText }}</p>
        <div
          v-if="state !== 'error'"
          class="progress"
          :class="{ dragging }"
          @pointerdown="onBarDown"
          @pointermove="onBarMove"
          @pointerup="onBarUp"
          @pointercancel="onBarUp"
        >
          <span :style="{ width: `${(dragging && durationSec ? dragSec / durationSec : progress) * 100}%` }"></span>
          <b
            v-if="dragging"
            class="drag-tip"
            :style="{ left: `${(durationSec ? dragSec / durationSec : 0) * 100}%` }"
          >
            {{ fmt(dragSec) }}
          </b>
        </div>
        <button class="sheet-bar" @click="sheetOpen = true">
          <span class="bar-left">
            {{ episodes.length ? `选集 · ${isComplete ? '已完结' : '更新中'} · 全 ${totalEpisodes} 集` : '选集 · 剪辑中' }}
          </span>
          <span class="bar-right">展开 ⌃</span>
        </button>
      </footer>

      <EpisodeSheet
        v-if="sheetOpen"
        :episodes="episodes"
        :current="currentNo"
        :autoplay="autoplay"
        :speed="speed"
        :profiles="profiles"
        :level="level"
        :active-level="activeLevel"
        @select="goTo"
        @close="sheetOpen = false"
        @update:autoplay="setAutoplay"
        @update:speed="setSpeed"
        @select-level="player.selectLevel"
      />

      <div v-if="unlock.confirming.value" class="unlock-mask" @click.self="unlock.cancel()">
        <div class="unlock-sheet" role="dialog" aria-label="解锁本集">
          <div class="unlock-bar"></div>
          <p class="unlock-title">解锁第 {{ currentNo }} 集</p>
          <div class="unlock-rows">
            <div class="unlock-row">
              <span>本集价格</span>
              <b class="gold">{{ coinPrice }} 金币</b>
            </div>
            <div class="unlock-row">
              <span>当前余额</span>
              <b>{{ unlock.balance.value ?? '—' }} 金币</b>
            </div>
          </div>
          <p v-if="unlock.hint.value" class="unlock-hint">{{ unlock.hint.value }}</p>
          <p class="unlock-note">解锁永久有效，金币不可提现、不可转让</p>
          <div class="unlock-actions">
            <button class="btn btn-ghost" :disabled="unlock.pending.value" @click="unlock.cancel()">
              再想想
            </button>
            <button
              class="btn btn-primary"
              :disabled="unlock.pending.value"
              @click="confirmUnlock"
            >
              {{ unlock.pending.value ? '解锁中…' : '确认解锁' }}
            </button>
          </div>
          <button v-if="unlock.insufficient.value" class="unlock-link" @click="goWallet">
            去我的金币看看
          </button>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.play {
  position: fixed;
  inset: 0;
  display: flex;
  justify-content: center;
  background: #000;
  overflow: hidden;
}

.col {
  position: relative;
  width: min(480px, 100%);
  height: 100vh;
  height: 100dvh;
  overflow: hidden;
  background: #000;
}

.backdrop {
  position: absolute;
  inset: -24px;
  background-size: cover;
  background-position: center 30%;
  filter: blur(28px) brightness(0.34) saturate(1.1);
}

.stage {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: contain;
  background: transparent;
}

.scrim {
  position: absolute;
  left: 0;
  right: 0;
  pointer-events: none;
}

.scrim.top {
  top: 0;
  height: 130px;
  background: linear-gradient(rgba(0, 0, 0, 0.62), transparent);
}

.scrim.bottom {
  bottom: 0;
  height: 190px;
  background: linear-gradient(transparent, rgba(0, 0, 0, 0.78));
}

.bar {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  z-index: 3;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: calc(10px + env(safe-area-inset-top, 0px)) 14px 10px;
}

.icon {
  width: 34px;
  height: 34px;
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  color: var(--text);
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  transition: background var(--dur-fast) var(--ease-out);
}

.icon svg {
  width: 18px;
  height: 18px;
}

.titles {
  flex: 1;
  min-width: 0;
}

.minor {
  position: absolute;
  top: calc(62px + env(safe-area-inset-top, 0px));
  right: 14px;
  z-index: 3;
  font-size: 10px;
  color: rgba(255, 255, 255, 0.42);
  letter-spacing: 0.2px;
  pointer-events: none;
  text-shadow: 0 1px 6px rgba(0, 0, 0, 0.6);
}

.drama {
  font-size: 14px;
  font-weight: 600;
  text-shadow: 0 1px 8px rgba(0, 0, 0, 0.6);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ep {
  margin-top: 2px;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.72);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.center {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
}

.spinner {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  border: 2px solid rgba(255, 255, 255, 0.22);
  border-top-color: #fff;
  animation: spin 0.9s linear infinite;
}

@keyframes spin {
  to {
    transform: rotate(1turn);
  }
}

.play-hint {
  position: absolute;
  inset: 0;
  margin: auto;
  width: 62px;
  height: 62px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: var(--surface-glass);
  border: 1px solid var(--line-strong);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.play-hint svg {
  width: 26px;
  height: 26px;
}

.glass {
  position: absolute;
  inset: 0;
  margin: auto;
  z-index: 4;
  width: 82%;
  height: fit-content;
  padding: 26px 20px;
  border-radius: var(--radius-l);
  text-align: center;
  background: rgba(20, 20, 24, 0.86);
  border: 1px solid rgba(255, 255, 255, 0.1);
  backdrop-filter: blur(20px);
  box-shadow: 0 20px 60px rgba(0, 0, 0, 0.6);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.glass-icon {
  width: 34px;
  height: 34px;
  color: var(--accent);
}

.glass-icon.gold {
  color: var(--gold);
}

.glass-icon svg {
  width: 100%;
  height: 100%;
}

.glass-title {
  font-size: 16px;
  font-weight: 700;
}

.glass-tip {
  font-size: 12px;
  color: var(--muted);
  line-height: 1.6;
}

/* 技术原因：仍给排查看，但降级成小字 */
.glass.error {
  width: min(76%, 300px);
}

.glass-detail {
  margin-top: 2px;
  max-width: 240px;
  font-size: 12px;
  line-height: 1.55;
  color: rgba(255, 255, 255, 0.62);
  word-break: break-word;
}

/* 锁集卡片顶部那行「剧名 · 第 N 集 / 共 M 集」 */
.glass-kicker {
  font-size: 11px;
  color: var(--muted);
  letter-spacing: 0.02em;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.glass-balance {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--muted);
}

.balance-link {
  padding: 2px 0;
  color: var(--gold);
  font-size: 12px;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.glass-actions {
  display: flex;
  gap: 8px;
  width: 100%;
  margin-top: 8px;
}

/* 播完面板贴底：上面文案、中间横滑推荐、下面原来是那两个按钮 */
.glass.fin {
  inset: auto 0 0 0;
  margin: 0 auto;
  width: 100%;
  max-width: 480px;
  align-items: stretch;
  text-align: left;
  border-radius: var(--radius-l) var(--radius-l) 0 0;
  border-bottom: none;
  padding: 20px 16px calc(18px + var(--safe-bottom));
  gap: 12px;
  max-height: 86%;
  overflow-y: auto;
}

.fin-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.fin-head .glass-icon {
  flex: 0 0 30px;
  width: 30px;
  height: 30px;
  color: var(--gold);
}

.fin-head .glass-icon svg {
  width: 100%;
  height: 100%;
}

.fin-head .glass-tip {
  margin-top: 2px;
  text-align: left;
}

.fin-label {
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--muted);
}

.fin-row {
  display: grid;
  grid-auto-flow: column;
  grid-auto-columns: 104px;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 4px;
  scrollbar-width: none;
  padding-left: 12px;
  padding-right: 12px;
  margin-left: -12px;
  margin-right: -12px;
  mask-image: var(--edge-fade);
  -webkit-mask-image: var(--edge-fade);
}

.fin-row::-webkit-scrollbar {
  display: none;
}

.fin-card {
  min-width: 0;
  cursor: pointer;
}

.fin-cover {
  position: relative;
  border-radius: var(--radius-s);
  overflow: hidden;
}

.fin-badge {
  position: absolute;
  top: 5px;
  left: 5px;
  padding: 1px 6px;
  border-radius: var(--radius-pill);
  font-size: 10px;
  font-weight: 600;
  color: #fff;
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(8px);
}

.fin-card h3 {
  margin-top: 6px;
  min-height: 2.7em; /* 两行留位，一行的剧名与两行的底边对齐 */
  font-size: 12px;
  font-weight: 600;
  line-height: 1.35;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.glass-actions .btn {
  flex: 1;
  height: 40px;
  font-size: 13px;
}

.rate-hint {
  position: absolute;
  top: 50%;
  left: 50%;
  z-index: 5;
  transform: translate(-50%, -50%);
  padding: 8px 16px;
  border-radius: var(--radius-pill);
  font-size: 12px;
  background: var(--overlay);
  border: 1px solid var(--line-strong);
  backdrop-filter: blur(8px);
}

.rail {
  position: absolute;
  right: 10px;
  bottom: 150px;
  z-index: 3;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.rail-btn {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 3px;
  color: #fff;
}

.rail-main {
  min-width: 38px;
  height: 38px;
  padding: 0 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius-m);
  font-size: 13px;
  font-weight: 600;
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.rail-main svg {
  width: 19px;
  height: 19px;
}

.rail-speed {
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.rail-btn em {
  font-style: normal;
  font-size: 10px;
  color: rgba(255, 255, 255, 0.78);
  text-shadow: 0 1px 6px rgba(0, 0, 0, 0.7);
}

.rail-btn.on .rail-main {
  color: var(--accent);
  border-color: rgba(255, 45, 85, 0.5);
  background: rgba(255, 45, 85, 0.16);
}

.hint-top {
  top: 40%;
}

.next-count {
  position: absolute;
  left: 50%;
  bottom: 108px;
  z-index: 6;
  transform: translateX(-50%);
  width: min(300px, calc(100% - 40px));
  padding: 16px;
  border-radius: var(--radius-l);
  text-align: center;
  background: rgba(20, 20, 24, 0.88);
  border: 1px solid var(--line);
  backdrop-filter: blur(14px);
  -webkit-backdrop-filter: blur(14px);
  box-shadow: var(--elev-3);
}

.next-title {
  font-size: 14px;
  font-weight: 600;
  color: #fff;
}

.next-sub {
  margin-top: 5px;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.62);
}

.next-actions {
  display: flex;
  gap: 10px;
  margin-top: 12px;
}

.next-actions .btn {
  flex: 1;
  height: 38px;
  font-size: 13px;
}

.bottom {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 3;
  padding: 0 12px calc(10px + var(--safe-bottom));
}

.time {
  margin-bottom: 6px;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.72);
  text-align: right;
  text-shadow: 0 1px 6px rgba(0, 0, 0, 0.7);
}

.progress {
  position: relative;
  height: 18px;
  display: flex;
  align-items: center;
  cursor: pointer;
  touch-action: none;
}

.progress.dragging::before {
  height: 4px;
}

.progress.dragging span {
  height: 4px;
}

.drag-tip {
  position: absolute;
  bottom: 24px;
  transform: translateX(-50%);
  padding: 3px 8px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
  background: rgba(0, 0, 0, 0.78);
  border: 1px solid rgba(255, 255, 255, 0.16);
  white-space: nowrap;
}

.progress::before {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  height: 2px;
  border-radius: 2px;
  /* 2px 的白线压在白婚纱、雪景这种浅画面上等于没有：底色提到 .42，
     再补一圈暗描边，明暗两种画面都能看见轨道还剩多少 */
  background: rgba(255, 255, 255, 0.42);
  box-shadow: 0 0 0 1px rgba(0, 0, 0, 0.22);
}

.progress span {
  position: relative;
  height: 2px;
  border-radius: 2px;
  background: var(--accent-grad);
}

/* thumb：手指按在 2px 的线上看不出抓住没有，给一个点；拖动时放大 */
.progress span::after {
  content: '';
  position: absolute;
  right: -5px;
  top: 50%;
  width: 10px;
  height: 10px;
  margin-top: -5px;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 0 1px rgba(0, 0, 0, 0.25), 0 2px 8px rgba(0, 0, 0, 0.5);
  transform: scale(1);
  transition: transform var(--dur-fast) var(--ease-out);
}

.progress.dragging span::after {
  transform: scale(1.4);
}

.sheet-bar {
  width: 100%;
  margin-top: 8px;
  height: 40px;
  padding: 0 14px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-radius: var(--radius-m);
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  color: #fff;
}

.bar-left {
  font-size: 12px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bar-right {
  flex: 0 0 auto;
  font-size: 11px;
  color: rgba(255, 255, 255, 0.66);
}

.unlock-mask {
  position: absolute;
  inset: 0;
  z-index: 40;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgba(0, 0, 0, 0.62);
  backdrop-filter: blur(6px);
  animation: fade 0.18s ease-out;
}

.unlock-sheet {
  width: 100%;
  padding: 10px 20px calc(22px + var(--safe-bottom));
  border-radius: var(--radius-l) var(--radius-l) 0 0;
  background: var(--surface);
  border-top: 1px solid var(--line-strong);
  box-shadow: 0 -18px 40px rgba(0, 0, 0, 0.5);
  animation: rise 0.22s cubic-bezier(0.2, 0.8, 0.3, 1);
}

.unlock-bar {
  width: 38px;
  height: 4px;
  margin: 0 auto 14px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.18);
}

.unlock-title {
  font-size: 16px;
  font-weight: 700;
  text-align: center;
}

.unlock-rows {
  margin: 16px 0 12px;
  border-radius: var(--radius-m);
  background: var(--surface-2);
  border: 1px solid var(--line);
  overflow: hidden;
}

.unlock-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 14px;
  font-size: 13px;
  color: var(--text-2);
}

.unlock-row + .unlock-row {
  border-top: 1px solid var(--line);
}

.unlock-row b {
  font-size: 14px;
  color: var(--text);
}

.unlock-row b.gold {
  color: var(--gold);
}

.unlock-hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: var(--accent);
  text-align: center;
}

.unlock-note {
  margin: 0 0 16px;
  font-size: 11px;
  color: var(--muted);
  text-align: center;
}

.unlock-actions {
  display: flex;
  gap: 10px;
}

.unlock-actions .btn {
  flex: 1;
}

.unlock-link {
  display: block;
  width: 100%;
  margin-top: 12px;
  padding: 6px 0;
  font-size: 12px;
  color: var(--gold);
  text-align: center;
}

@keyframes fade {
  from {
    opacity: 0;
  }
}

@keyframes rise {
  from {
    transform: translateY(18px);
    opacity: 0.4;
  }
}
</style>