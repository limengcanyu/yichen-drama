<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getCollection } from '../api/content'
import { trackEvent } from '../api/events'
import { ApiError } from '../api/http'
import PosterCover from '../components/PosterCover.vue'
import HeatTag from '../components/HeatTag.vue'
import type { CollectionDetail } from '../api/types'

const props = defineProps<{ id: string }>()

const router = useRouter()
const detail = ref<CollectionDetail>()
const loading = ref(false)
const error = ref('')
/** 专题被下架或根本不存在：后端回 30006，页面给空态而不是白屏 */
const gone = ref(false)

const dramas = computed(() => detail.value?.dramas ?? [])

function goBack() {
  if (window.history.length > 1) router.back()
  else void router.replace('/')
}

function goHome() {
  void router.replace('/')
}

function openDrama(id: number) {
  // 先报再跳：trackEvent 的 fetch 带 keepalive，路由切换不会掐断（D-107）
  trackEvent('collection_click', { collectionId: Number(props.id), dramaId: id, page: 'collection' })
  void router.push(`/drama/${id}`)
}

async function load() {
  loading.value = true
  error.value = ''
  gone.value = false
  try {
    detail.value = await getCollection(Number(props.id))
    // 进入算在「拿到内容」之后：下架（30006）与加载失败时用户没看到东西（D-106）
    trackEvent('collection_view', { collectionId: Number(props.id), page: 'collection' })
  } catch (e) {
    if (e instanceof ApiError && e.code === 30006) {
      detail.value = undefined
      gone.value = true
    } else {
      error.value = e instanceof Error ? e.message : '加载失败，请稍后重试'
    }
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <main class="collection">
    <header class="top">
      <button class="back tap" aria-label="返回" @click="goBack">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M15 5 8 12l7 7" />
        </svg>
      </button>
      <div class="head">
        <h1 class="title">{{ detail?.name || '专题' }}</h1>
        <p v-if="detail?.summary" class="hint">{{ detail.summary }}</p>
      </div>
      <span v-if="dramas.length" class="count">{{ dramas.length }} 部</span>
    </header>

    <p v-if="error" class="state">
      {{ error }}
      <button class="retry" @click="load">重试</button>
    </p>

    <section v-if="loading && !dramas.length" class="grid">
      <div v-for="i in 4" :key="i" class="card">
        <div class="skeleton cover-ph"></div>
        <div class="skeleton line" style="width: 72%"></div>
        <div class="skeleton line" style="width: 44%"></div>
      </div>
    </section>

    <section v-else-if="dramas.length" class="grid">
      <article v-for="d in dramas" :key="d.id" class="card tap" @click="openDrama(d.id)">
        <div class="cover">
          <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
          <span class="badge">{{ d.totalEpisodes }} 集全</span>
          <HeatTag class="heat" :value="d.heat" />
        </div>
        <h2 class="name">{{ d.title }}</h2>
        <p class="sub">{{ d.subtitle || '易宸短剧出品' }}</p>
      </article>
    </section>

    <div v-else-if="!loading && !error" class="empty">
      <div class="empty-icon">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M12 3.5 3.5 8l8.5 4.5L20.5 8 12 3.5Z" />
          <path d="M3.5 12.5 12 17l8.5-4.5" />
          <path d="M3.5 16.5 12 21l8.5-4.5" />
        </svg>
      </div>
      <p class="empty-title">{{ gone ? '这个专题已下线' : '这个专题暂时没有可看的剧' }}</p>
      <p class="empty-sub">{{ gone ? '运营可能把它收起来了，去首页看看别的' : '运营还在选片，过会儿再来' }}</p>
      <button class="empty-btn tap" @click="goHome">回首页</button>
    </div>
  </main>
</template>

<style scoped>
.collection {
  padding: 0 14px 28px;
}

.top {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 0 10px;
  background: var(--head-bg);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
}

.back {
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  color: var(--text);
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
}

.back svg {
  width: 18px;
  height: 18px;
}

.back path {
  fill: none;
  stroke: currentColor;
  stroke-width: 2;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.head {
  flex: 1;
  min-width: 0;
}

.title {
  font-size: 19px;
  font-weight: 800;
  letter-spacing: 0.5px;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 一句话文案是专题和「第二个剧场」的区别所在，留一行半的位置 */
.hint {
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.35;
  color: var(--muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.count {
  flex: none;
  font-size: 11px;
  color: var(--muted);
  font-variant-numeric: tabular-nums;
}

.grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 14px 12px;
  margin-top: 6px;
}

.card {
  min-width: 0;
  cursor: pointer;
}

.cover {
  position: relative;
  border-radius: var(--radius-m);
  overflow: hidden;
  box-shadow: var(--shadow-card);
}

.badge {
  position: absolute;
  top: 8px;
  left: 8px;
  padding: 3px 9px;
  border-radius: var(--radius-pill);
  font-size: 10px;
  font-weight: 600;
  color: #fff;
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

/* 位置由页面给，字号与配色交给 HeatTag */
.heat {
  position: absolute;
  left: 9px;
  bottom: 8px;
  text-shadow: 0 1px 6px rgba(0, 0, 0, 0.6);
}

.heat svg {
  width: 12px;
  height: 12px;
  filter: drop-shadow(0 0 6px rgba(255, 192, 70, 0.45));
}

.name {
  margin-top: 9px;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.35;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sub {
  margin-top: 3px;
  font-size: 11px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cover-ph {
  aspect-ratio: 3 / 4;
  border-radius: var(--radius-m);
}

.line {
  height: 12px;
  margin-top: 9px;
  border-radius: 6px;
}

.skeleton {
  background: linear-gradient(100deg, var(--surface-2), #26262e, var(--surface-2));
  background-size: 200% 100%;
  animation: shimmer 1.2s linear infinite;
}

@keyframes shimmer {
  from {
    background-position: 200% 0;
  }
  to {
    background-position: -200% 0;
  }
}

.state {
  padding: 40px 0;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
}

.retry {
  margin-left: 8px;
  color: var(--accent);
  font-size: 13px;
}

.empty {
  margin-top: 72px;
  text-align: center;
}

.empty-icon svg {
  width: 44px;
  height: 44px;
  color: var(--ink-ghost, var(--muted));
  opacity: 0.7;
}

.empty-icon path {
  fill: none;
  stroke: currentColor;
  stroke-width: 1.5;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.empty-title {
  margin-top: 14px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
}

.empty-sub {
  margin-top: 6px;
  font-size: 12px;
  color: var(--muted);
}

.empty-btn {
  margin-top: 18px;
  padding: 9px 22px;
  border-radius: var(--radius-pill);
  font-size: 13px;
  font-weight: 600;
  color: #fff;
  background: var(--accent-grad);
}
</style>