<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getDrama, getRelatedDramas } from '../api/content'
import { trackEvent } from '../api/events'
import { fetchDramaProgress } from '../api/playback'
import { toggleFavorite } from '../api/favorite'
import { ApiError } from '../api/http'
import type { DramaBrief, DramaDetail, DramaProgress, Episode } from '../api/types'
import { useAuthStore } from '../stores/auth'
import { useFavoriteToggle } from '../composables/useFavoriteToggle'
import PosterCover from '../components/PosterCover.vue'
import HeatTag from '../components/HeatTag.vue'

const props = defineProps<{ dramaId: string }>()
const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const drama = ref<DramaDetail | null>(null)
const related = ref<DramaBrief[]>([])
const progress = ref<DramaProgress | null>(null)
const loading = ref(true)
const error = ref('')

const dramaId = computed(() => Number(props.dramaId))
const firstEpisode = computed(() => drama.value?.episodes[0] ?? null)
const freeCount = computed(() => drama.value?.episodes.filter((e) => e.free).length ?? 0)
/** 只有未看完才有「续播」语义，看完了就不标 */
const resumeNo = computed(() =>
  progress.value && !progress.value.finished ? progress.value.episodeNo : null
)
const resumeHint = computed(() => {
  if (resumeNo.value) return `上次看到第 ${resumeNo.value} 集`
  return auth.loggedIn ? '看过的进度会自动保存' : '登录后可保留观看进度'
})

function isResume(e: Episode) {
  return resumeNo.value === e.no
}

/** 续播点：没看完就是那一集，看完了接着看下一集，最后一集看完了就没有续播点 */
const resumeTarget = computed(() => {
  const p = progress.value
  if (!p) return null
  if (!p.finished) return p.episodeNo
  const list = drama.value?.episodes ?? []
  const i = list.findIndex((e) => e.no === p.episodeNo)
  if (i < 0 || i >= list.length - 1) return null
  return list[i + 1].no
})

/** 后端只下发已转码的集，一部还在处理的剧这一屏没有集可选 */
const playable = computed(() => (drama.value?.episodes.length ?? 0) > 0)

const ctaText = computed(() => {
  if (!playable.value) return '还在准备中'
  return resumeTarget.value ? `继续观看 · 第 ${resumeTarget.value} 集` : '立即观看'
})

const {
  favorited,
  pending: favoritePending,
  hint: favoriteHint,
  sync: syncFavorite,
  toggle: toggleFav
} = useFavoriteToggle(false, {
  toggle: (id, favorite) => auth.withAuth((token) => toggleFavorite(token, id, favorite)),
  isLoggedIn: () => auth.loggedIn,
  // 未登录只跳登录，登录回来再看详情接口怎么给（不替他自动追剧）
  requireLogin: () =>
    void router.push({ path: '/login', query: { redirect: route.fullPath } })
})

async function load() {
  loading.value = true
  error.value = ''
  try {
    const detail = await auth.withAuth((token) => getDrama(dramaId.value, token))
    drama.value = detail
    syncFavorite(detail.favorited ?? false)
    trackEvent('detail_view', { dramaId: dramaId.value, page: 'detail' })
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '加载失败'
  } finally {
    loading.value = false
  }
}

/** 猜你喜欢是附属区块：失败了就整块不出现，不能把详情页拖成错误页 */
async function loadRelated() {
  try {
    related.value = await getRelatedDramas(dramaId.value)
  } catch {
    related.value = []
  }
}

function play(episode: Episode) {
  if (!episode.free && !auth.loggedIn) {
    void router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  void router.push(`/play/${dramaId.value}/${episode.no}`)
}

function onFavorite() {
  void toggleFav(dramaId.value)
}

function startWatching() {
  const target = resumeTarget.value
    ? drama.value?.episodes.find((e) => e.no === resumeTarget.value)
    : null
  const episode = target ?? firstEpisode.value ?? drama.value?.episodes[0]
  if (episode) play(episode)
}

function openRelated(id: number) {
  if (id === dramaId.value) return
  void router.push(`/drama/${id}`)
  window.scrollTo({ top: 0 })
}

function back() {
  if (window.history.length > 1) router.back()
  else void router.push('/')
}

async function loadProgress() {
  if (!auth.loggedIn) {
    progress.value = null
    return
  }
  try {
    progress.value = await auth.withAuth((token) => fetchDramaProgress(token, dramaId.value))
  } catch {
    progress.value = null
  }
}

onMounted(() => {
  void load()
  void loadRelated()
  void loadProgress()
})

// 从「猜你喜欢」进另一部剧时路由变了但组件被复用，必须重拉，否则停在上一部的内容上
watch(
  () => props.dramaId,
  () => {
    related.value = []
    progress.value = null
    void load()
    void loadRelated()
    void loadProgress()
  }
)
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
        <PosterCover
          :drama-id="drama.id"
          :title="drama.title"
          :cover-url="drama.coverUrl"
          ratio="9:16"
          shade="hero"
        />
      </div>

      <section class="body">
        <h1 class="title">{{ drama.title }}</h1>
        <p v-if="drama.subtitle" class="subtitle">{{ drama.subtitle }}</p>

        <div class="chips">
          <span class="pill">全 {{ drama.totalEpisodes }} 集</span>
          <span v-if="drama.episodes.length" class="pill">{{ freeCount }} 集免费</span>
          <span class="pill hot"><HeatTag :value="drama.heat" size="md" /></span>
        </div>

        <!-- 后端没有 description 字段，没有就不占位，也不编一句所有剧共用的文案 -->
        <p v-if="drama.description" class="desc">{{ drama.description }}</p>

        <div class="section-head">
          <h2>选集</h2>
          <span class="tip">{{ resumeHint }}</span>
        </div>

        <div v-if="drama.episodes.length" class="eps">
          <button
            v-for="e in drama.episodes"
            :key="e.id"
            class="ep"
            :class="{ locked: e.locked && !e.free, resume: isResume(e) }"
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
            <span v-if="isResume(e)" class="ep-progress">
              <span :style="{ width: `${Math.max(8, progress?.percent ?? 0)}%` }"></span>
            </span>
          </button>
        </div>
        <p v-else class="state">还没有可播的集</p>
      </section>

      <section v-if="related.length" class="related">
        <div class="section-head">
          <h2>猜你喜欢</h2>
          <span class="tip">同类型的高热剧</span>
        </div>
        <div class="rel-row">
          <article v-for="d in related" :key="d.id" class="rel-card tap" @click="openRelated(d.id)">
            <div class="rel-cover">
              <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
              <span class="rel-badge">{{ d.totalEpisodes }} 集全</span>
            </div>
            <h3>{{ d.title }}</h3>
            <p>{{ d.subtitle || '易宸短剧出品' }}</p>
          </article>
        </div>
      </section>

      <div class="cta">
        <p v-if="favoriteHint" class="cta-hint">{{ favoriteHint }}</p>
        <div class="cta-row">
          <button
            class="btn btn-fav"
            :class="{ on: favorited }"
            :disabled="favoritePending"
            :aria-pressed="favorited"
            @click="onFavorite"
          >
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path
                v-if="favorited"
                d="M7 4h10a1 1 0 0 1 1 1v15l-6-3.6L6 20V5a1 1 0 0 1 1-1z"
                fill="currentColor"
              />
              <path
                v-else
                d="M7 4.8h10a.8.8 0 0 1 .8.8v13.5l-5.8-3.5-5.8 3.5V5.6a.8.8 0 0 1 .8-.8z"
                fill="none"
                stroke="currentColor"
                stroke-width="1.6"
                stroke-linejoin="round"
              />
            </svg>
            {{ favorited ? '已追剧' : '追剧' }}
          </button>
          <button class="btn btn-primary start" :disabled="!playable" @click="startWatching">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5.5v13l11-6.5z" fill="currentColor" /></svg>
            {{ ctaText }}
          </button>
        </div>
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
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 10px;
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
  transition:
    background var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out),
    transform var(--dur-fast) var(--ease-out);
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

/* 上次看到的那一集：金色描边 + 底部进度条，不占格子内容的空间。
   金色在本页只表示「看到哪儿」，付费集不再用金色，避免两种含义抢色。 */
.ep.resume {
  border-color: rgba(255, 192, 70, 0.72);
  background: rgba(255, 192, 70, 0.1);
  box-shadow: 0 6px 18px -12px rgba(255, 192, 70, 0.9);
}

.ep.resume .no {
  color: var(--gold);
}

.ep-progress {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 3px;
  overflow: hidden;
  border-radius: 0 0 var(--radius-s) var(--radius-s);
  background: rgba(255, 255, 255, 0.08);
}

.ep-progress span {
  display: block;
  height: 100%;
  background: var(--gold);
}

.ep .tag svg {
  width: 10px;
  height: 10px;
}


.related {
  position: relative;
  z-index: 2;
  padding: 0 16px 8px;
}

/* 横向滚动而不是两列网格：一屏露出 3 部多一点，暗示还有 */
.rel-row {
  display: grid;
  grid-auto-flow: column;
  grid-auto-columns: 104px;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 6px;
  scrollbar-width: none;
  -webkit-overflow-scrolling: touch;
  /* 两端渐隐落在留白上，首尾卡片的名字不被裁 */
  padding-left: 12px;
  padding-right: 12px;
  margin-left: -12px;
  margin-right: -12px;
  mask-image: var(--edge-fade);
  -webkit-mask-image: var(--edge-fade);
}

.rel-row::-webkit-scrollbar {
  display: none;
}

.rel-card {
  min-width: 0;
  cursor: pointer;
}

.rel-cover {
  position: relative;
  border-radius: var(--radius-m);
  overflow: hidden;
}

.rel-badge {
  position: absolute;
  top: 6px;
  left: 6px;
  padding: 2px 7px;
  border-radius: var(--radius-pill);
  font-size: 10px;
  font-weight: 600;
  color: #fff;
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.rel-card h3 {
  margin-top: 8px;
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
  /* 留够两行：一行的剧名与两行的剧名下面，副标题才在同一条基线上 */
  min-height: 2.7em;
  overflow: hidden;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.rel-card p {
  margin-top: 2px;
  font-size: 11px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.cta {
  position: fixed;
  bottom: 0;
  left: 50%;
  transform: translateX(-50%);
  width: 100%;
  max-width: 480px;
  padding: 12px 16px calc(14px + var(--safe-bottom));
  background: var(--foot-bg);
}

.btn.start:disabled {
  background: rgba(255, 255, 255, 0.1);
  box-shadow: none;
  color: rgba(255, 255, 255, 0.5);
}

.cta-hint {
  margin-bottom: 8px;
  font-size: 12px;
  line-height: 1.45;
  color: var(--accent-ink);
}

.cta-row {
  display: flex;
  gap: 10px;
}

.btn-fav {
  /* 固定宽度会让「追剧/已追剧」在 96px 处换行成竖排，这里改为按内容撑开并禁止折行 */
  flex: 0 0 auto;
  min-width: 96px;
  padding: 0 18px;
  white-space: nowrap;
  height: 48px;
  font-size: 14px;
  color: var(--text);
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid var(--line);
}

.btn-fav svg {
  width: 17px;
  height: 17px;
}

.btn-fav.on {
  color: var(--gold);
  background: rgba(255, 192, 70, 0.12);
  border-color: rgba(255, 192, 70, 0.34);
}

.start {
  flex: 1;
  height: 48px;
  font-size: 16px;
  white-space: nowrap;
}

.start svg {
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