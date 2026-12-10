<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import type HlsType from 'hls.js'

const props = defineProps<{ dramaId: string; episodeNo: string }>()

const video = ref<HTMLVideoElement | null>(null)
const message = ref('正在获取播放地址…')
const levels = ref<string[]>([])
const currentLevel = ref(-1)

let hls: HlsType | null = null
let lastRefreshAt = 0

async function fetchPlayInfo(): Promise<{ masterUrl: string; profiles: string[] }> {
  const res = await fetch(`/api/v1/play/${props.dramaId}/episodes/${props.episodeNo}`)
  const body = await res.json()
  if (body.code !== 0) {
    throw new Error(body.message ?? '取播放地址失败')
  }
  return { masterUrl: body.data.masterUrl, profiles: body.data.profiles ?? [] }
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

function destroyHls() {
  hls?.destroy()
  hls = null
}

async function start(resumeAt = 0) {
  const el = video.value
  if (!el) return
  try {
    const { masterUrl, profiles } = await fetchPlayInfo()
    levels.value = profiles

    // 按需加载：首页不背 hls.js 的体积
    const { default: Hls } = await import('hls.js')

    if (Hls.isSupported()) {
      hls = new Hls({ lowLatencyMode: false, maxBufferLength: 20 })
      hls.loadSource(masterUrl)
      hls.attachMedia(el)
      hls.on(Hls.Events.ERROR, (_event, data) => {
        if (data.fatal) {
          if (data.response?.code === 403) {
            void reload('播放凭证已过期')
          } else {
            message.value = `播放出错：${data.details}`
          }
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
      el.src = masterUrl
      message.value = ''
    } else {
      message.value = '当前浏览器不支持 HLS 播放'
    }
  } catch (e) {
    message.value = e instanceof Error ? e.message : '播放地址获取失败'
  }
}

function switchLevel(index: number) {
  if (!hls) return
  currentLevel.value = index
  hls.currentLevel = index
}

onMounted(() => void start())
onBeforeUnmount(destroyHls)
</script>

<template>
  <main class="play">
    <header>
      <h1>易宸短剧</h1>
      <p class="meta">第 {{ episodeNo }} 集 · 剧 {{ dramaId }}</p>
    </header>

    <div class="stage">
      <video ref="video" playsinline controls preload="metadata" @playing="message = ''"></video>
      <p v-if="message" class="message">{{ message }}</p>
    </div>

    <div v-if="levels.length" class="levels">
      <button :class="{ active: currentLevel === -1 }" @click="switchLevel(-1)">自动</button>
      <button v-for="(p, i) in levels" :key="p" :class="{ active: currentLevel === i }" @click="switchLevel(i)">
        {{ p }}
      </button>
    </div>
  </main>
</template>

<style scoped>
.play {
  min-height: 100vh;
  background: #0f0f12;
  color: #f5f5f7;
  font-family: -apple-system, "PingFang SC", sans-serif;
  padding: 16px;
  box-sizing: border-box;
}

header h1 {
  font-size: 20px;
  margin: 0 0 4px;
}

.meta {
  color: #8a8a92;
  font-size: 13px;
  margin: 0 0 12px;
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
</style>