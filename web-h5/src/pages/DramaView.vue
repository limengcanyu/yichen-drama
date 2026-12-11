<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getDrama } from '../api/content'
import { ApiError } from '../api/http'
import type { DramaDetail, Episode } from '../api/types'
import { useAuthStore } from '../stores/auth'
import PosterCover from '../components/PosterCover.vue'

const props = defineProps<{ dramaId: string }>()
const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const drama = ref<DramaDetail | null>(null)
const loading = ref(true)
const error = ref('')
const notice = ref('')

const dramaId = computed(() => Number(props.dramaId))
const firstEpisode = computed(() => drama.value?.episodes[0] ?? null)
const freeCount = computed(() => drama.value?.episodes.filter((e) => e.free).length ?? 0)

async function load() {
  loading.value = true
  error.value = ''
  try {
    drama.value = await getDrama(dramaId.value)
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '加载失败'
  } finally {
    loading.value = false
  }
}

function play(episode: Episode) {
  notice.value = ''
  if (!episode.free && !auth.loggedIn) {
    void router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  if (!episode.free) {
    notice.value = `第 ${episode.no} 集需 ${episode.coinPrice} 金币解锁，金币功能在 P4 上线`
    return
  }
  void router.push(`/play/${dramaId.value}/${episode.no}`)
}

function startWatching() {
  if (firstEpisode.value) {
    play(firstEpisode.value)
  } else if (drama.value?.episodes.length) {
    play(drama.value.episodes[0])
  }
}

function back() {
  if (window.history.length > 1) router.back()
  else void router.push('/')
}

onMounted(load)
</script>

<template>
  <main class="detail">
    <button class="back" aria-label="返回" @click="back">
      <svg viewBox="0 0 24 24"><path d="M15 5 8 12l7 7" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
    </button>

    <div v-if="loading" class="hero skeleton"></div>

    <p v-else-if="error" class="state">
      {{ error }}
      <button class="retry" @click="load">重试</button>
    </p>

    <template v-else-if="drama">
      <div class="hero">
        <PosterCover :drama-id="drama.id" :title="drama.title" :cover-url="drama.coverUrl" ratio="9:16" />
        <div class="hero-shade"></div>
      </div>

      <section class="body">
        <h1 class="title">{{ drama.title }}</h1>
        <p v-if="drama.subtitle" class="subtitle">{{ drama.subtitle }}</p>

        <div class="chips">
          <span class="pill">全 {{ drama.totalEpisodes }} 集</span>
          <span class="pill">{{ freeCount }} 集免费</span>
          <span class="pill hot">🔥 {{ drama.heat }}</span>
        </div>

        <p v-if="drama.description" class="desc">{{ drama.description }}</p>
        <p v-else class="desc">落魄千金与冷面总裁的一纸婚约，从互相试探到并肩破局。</p>

        <div class="section-head">
          <h2>选集</h2>
          <span class="tip">{{ auth.loggedIn ? '看过的进度会自动保存' : '登录后可保留观看进度' }}</span>
        </div>

        <div v-if="drama.episodes.length" class="eps">
          <button
            v-for="e in drama.episodes"
            :key="e.id"
            class="ep"
            :class="{ locked: e.locked && !e.free }"
            @click="play(e)"
          >
            <span class="no">{{ e.no }}</span>
            <span v-if="e.free" class="tag free">免费</span>
            <span v-else class="tag">
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path d="M7 10V8a5 5 0 0 1 10 0v2" fill="none" stroke="currentColor" stroke-width="1.8" />
                <rect x="4.5" y="10" width="15" height="10" rx="2.5" fill="currentColor" />
              </svg>
              {{ e.coinPrice }}
            </span>
          </button>
        </div>
        <p v-else class="state">还没有可播的集</p>

        <p v-if="notice" class="notice">{{ notice }}</p>
      </section>

      <div class="cta">
        <button class="btn btn-primary wide" @click="startWatching">
          <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5.5v13l11-6.5z" fill="currentColor" /></svg>
          立即观看
        </button>
      </div>
    </template>
  </main>
</template>

<style scoped>
.detail {
  position: relative;
  min-height: 100vh;
  padding-bottom: 96px;
}

.back {
  position: fixed;
  top: 14px;
  left: max(calc((100vw - 480px) / 2 + 14px), 14px);
  z-index: 30;
  width: 34px;
  height: 34px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  color: #fff;
  background: rgba(0, 0, 0, 0.45);
  backdrop-filter: blur(10px);
  border: 1px solid var(--line);
}

.back svg {
  width: 18px;
  height: 18px;
}

.hero {
  position: relative;
  height: 62vh;
  max-height: 560px;
  overflow: hidden;
}

.hero :deep(.poster) {
  height: 100%;
  border-radius: 0;
}

.hero-shade {
  position: absolute;
  inset: 0;
  background:
    linear-gradient(180deg, rgba(8, 8, 10, 0.55) 0%, rgba(8, 8, 10, 0) 28%),
    linear-gradient(0deg, var(--bg) 2%, rgba(8, 8, 10, 0.75) 22%, rgba(8, 8, 10, 0) 55%);
}

.body {
  position: relative;
  margin-top: -56px;
  padding: 0 16px;
  z-index: 2;
}

.title {
  font-size: 23px;
  font-weight: 800;
  letter-spacing: 0.5px;
  line-height: 1.3;
}

.subtitle {
  margin-top: 6px;
  font-size: 13px;
  color: var(--text-2);
}

.chips {
  display: flex;
  gap: 8px;
  margin-top: 12px;
  flex-wrap: wrap;
}

.pill {
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 11px;
  color: var(--text-2);
  background: var(--surface);
  border: 1px solid var(--line);
}

.pill.hot {
  color: var(--gold);
  border-color: rgba(255, 192, 70, 0.28);
  background: rgba(255, 192, 70, 0.1);
}

.desc {
  margin-top: 14px;
  font-size: 13px;
  line-height: 1.75;
  color: var(--text-2);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin: 24px 0 12px;
}

.section-head h2 {
  font-size: 16px;
  font-weight: 700;
}

.tip {
  font-size: 11px;
  color: var(--muted);
}

.eps {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
}

.ep {
  position: relative;
  aspect-ratio: 16 / 11;
  border-radius: var(--radius-s);
  background: var(--surface);
  border: 1px solid var(--line);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  transition: all 0.16s ease;
}

.ep:active {
  transform: scale(0.96);
}

.ep .no {
  font-size: 15px;
  font-weight: 700;
}

.ep .tag {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 10px;
  color: var(--muted);
}

.ep .tag.free {
  color: #4ade80;
}

.ep .tag svg {
  width: 10px;
  height: 10px;
}

.ep.locked {
  background: linear-gradient(160deg, rgba(255, 192, 70, 0.14), var(--surface));
  border-color: rgba(255, 192, 70, 0.24);
}

.ep.locked .tag {
  color: var(--gold);
}

.notice {
  margin-top: 14px;
  padding: 11px 13px;
  border-radius: var(--radius-s);
  background: var(--accent-soft);
  border: 1px solid rgba(255, 45, 85, 0.24);
  color: #ffb3c1;
  font-size: 12px;
  line-height: 1.5;
}

.cta {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: 480px;
  padding: 12px 16px calc(14px + var(--safe-bottom));
  background: linear-gradient(180deg, rgba(8, 8, 10, 0), rgba(8, 8, 10, 0.92) 42%);
}

.wide {
  width: 100%;
  height: 48px;
  font-size: 16px;
}

.wide svg {
  width: 18px;
  height: 18px;
}

.state {
  padding: 60px 16px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
}

.retry {
  margin-left: 6px;
  color: var(--accent);
}
</style>