<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import type HlsType from 'hls.js'
import { getDrama } from '../api/content'
import { ApiError } from '../api/http'
import { fetchPlayInfo } from '../api/play'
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

const episodeNos = computed(() => drama.value?.episodes.map((e) => e.no) ?? [])
const currentIndex = computed(() => episodeNos.value.indexOf(episodeNo.value))
const prevNo = computed(() => (currentIndex.value > 0 ? episodeNos.value[currentIndex.value - 1] : null))
const nextNo = computed(() => {
  const list = episodeNos.value
  if (currentIndex.value < 0 || currentIndex.value >= list.length - 1) return null
  return list[currentIndex.value + 1]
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
    // 集列表只用于上一集/下一集，取不到不影响播放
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

    // 按需加载：首页不背 hls.js 的体积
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
        if (resumeAt > 0) el.currentTime = resumeAt
        void el.play().catch(() => {
          message.value = '已就绪，点播放开始'
        })
      })
    } else if (el.canPlayType('application/vnd.apple.mpegurl')) {
      // Safari 系原生支持 HLS，不引 hls.js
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

onBeforeUnmount(destroyHls)
</script>

<template>
  <main class="play">
    <button class="back" @click="goDetail">← {{ drama?.title ?? '返回详情' }}</button>

    <p class="meta">
      第 {{ episodeNo }} 集<template v-if="currentEpisode?.title"> · {{ currentEpisode.title }}</template>
    </p>

    <div class="stage">
      <video
        v-show="state === 'none' || state === 'loading'"
        ref="video"
        playsinline
        controls
        preload="metadata"
        @playing="message = ''"
      ></video>

      <div v-if="state === 'login'" class="overlay">
        <p>登录后可观看本集</p>
        <button class="primary" @click="goLogin">去登录</button>
      </div>

      <div v-else-if="state === 'locked'" class="overlay">
        <p>本集需 {{ coinPrice }} 金币解锁</p>
        <p class="tiny">金币与支付在 P4 上线</p>
        <button class="primary" @click="goDetail">回详情看看</button>
      </div>

      <p v-if="message" class="message">{{ message }}</p>
    </div>

    <div v-if="levels.length" class="levels">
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

    <div class="nav">
      <button :disabled="prevNo === null" @click="goEpisode(prevNo)">上一集</button>
      <button :disabled="nextNo === null" @click="goEpisode(nextNo)">下一集</button>
    </div>
  </main>
</template>

<style scoped>
.play {
  min-height: 100vh;
  padding: 20px 16px 40px;
  box-sizing: border-box;
}

.back {
  border: none;
  background: none;
  color: #8a8a92;
  font-size: 14px;
  padding: 0;
}

.meta {
  color: #6f6f78;
  font-size: 13px;
  margin: 8px 0 12px;
}

.stage {
  position: relative;
  background: #000;
  border-radius: 10px;
  overflow: hidden;
  aspect-ratio: 16 / 9;
}

video {
  width: 100%;
  height: 100%;
  display: block;
}

.overlay {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  background: rgba(10, 10, 12, 0.92);
  font-size: 14px;
  color: #f5f5f7;
  text-align: center;
  padding: 16px;
  box-sizing: border-box;
}

.overlay .tiny {
  margin: 0;
  font-size: 12px;
  color: #8a8a92;
}

.primary {
  padding: 9px 20px;
  border-radius: 999px;
  border: none;
  background: #ff5f6d;
  color: #fff;
  font-size: 13px;
}

.message {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 44px;
  text-align: center;
  font-size: 13px;
  color: #cfcfd6;
}

.levels {
  display: flex;
  gap: 8px;
  margin-top: 12px;
}

.levels button {
  flex: none;
  padding: 6px 12px;
  border-radius: 999px;
  border: 1px solid #333;
  background: transparent;
  color: #cfcfd6;
  font-size: 12px;
}

.levels button.active {
  border-color: #6ea8fe;
  color: #6ea8fe;
}

.nav {
  display: flex;
  gap: 10px;
  margin-top: 18px;
}

.nav button {
  flex: 1;
  padding: 11px;
  border-radius: 10px;
  border: 1px solid #2e2e34;
  background: transparent;
  color: #cfcfd6;
  font-size: 14px;
}

.nav button:disabled {
  color: #4a4a55;
}
</style>