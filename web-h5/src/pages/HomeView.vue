<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listCategories, listDramas } from '../api/content'
import { ApiError } from '../api/http'
import type { Category, DramaBrief } from '../api/types'
import { useAuthStore } from '../stores/auth'
import PosterCover from '../components/PosterCover.vue'
import { heatLabel } from '../utils/heat'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const categories = ref<Category[]>([])
const dramas = ref<DramaBrief[]>([])
const total = ref(0)
const page = ref(1)
const size = 12
const categoryId = ref<number | undefined>(undefined)
const sort = ref<'hot' | 'new'>('hot')
const loading = ref(false)
const error = ref('')

const hasMore = computed(() => dramas.value.length < total.value)

async function loadCategories() {
  try {
    categories.value = await listCategories()
  } catch {
    categories.value = []
  }
}

async function loadDramas(reset: boolean) {
  if (loading.value) return
  loading.value = true
  error.value = ''
  try {
    const target = reset ? 1 : page.value + 1
    const result = await listDramas({
      categoryId: categoryId.value,
      sort: sort.value,
      page: target,
      size
    })
    dramas.value = reset ? result.list : [...dramas.value, ...result.list]
    total.value = result.total
    page.value = target
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '加载失败'
    if (reset) dramas.value = []
  } finally {
    loading.value = false
  }
}

function pickCategory(id?: number) {
  if (categoryId.value === id) return
  categoryId.value = id
  void loadDramas(true)
}

function pickSort(value: 'hot' | 'new') {
  if (sort.value === value) return
  sort.value = value
  void loadDramas(true)
}

function openDrama(id: number) {
  void router.push(`/drama/${id}`)
}

function openSearch() {
  void router.push('/search')
}

function openMe() {
  void router.push(auth.loggedIn ? '/me' : { path: '/login', query: { redirect: '/me' } })
}

onMounted(async () => {
  // 从剧场「查看全部」跳过来时带 ?categoryId=，预选该分类
  const fromQuery = Number(route.query.categoryId)
  if (Number.isFinite(fromQuery) && fromQuery > 0) categoryId.value = fromQuery
  await loadCategories()
  await loadDramas(true)
})
</script>

<template>
  <main class="home">
    <header class="top">
      <div class="brand">
        <span class="logo">易宸</span>
        <span class="slogan">每天一部，下饭刚刚好</span>
      </div>
      <button class="avatar" :class="{ on: auth.loggedIn }" @click="openMe">
        {{ auth.loggedIn ? (auth.user?.nickname ?? '我').slice(-2) : '登录' }}
      </button>
    </header>

    <button class="search-entry" aria-label="搜索剧集" @click="openSearch">
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <circle cx="11" cy="11" r="6.5" />
        <path d="M16 16l4.5 4.5" />
      </svg>
      <span>搜剧名 / 关键词</span>
    </button>

    <div class="cats">
      <button class="chip" :class="{ on: categoryId === undefined }" @click="pickCategory(undefined)">
        推荐
      </button>
      <button
        v-for="c in categories"
        :key="c.id"
        class="chip"
        :class="{ on: categoryId === c.id }"
        @click="pickCategory(c.id)"
      >
        {{ c.name }}
      </button>
    </div>

    <div class="sorts">
      <button :class="{ on: sort === 'hot' }" @click="pickSort('hot')">最热</button>
      <span class="dot">·</span>
      <button :class="{ on: sort === 'new' }" @click="pickSort('new')">最新</button>
      <span class="count">{{ total }} 部</span>
    </div>

    <p v-if="error" class="state">
      {{ error }}
      <button class="retry" @click="loadDramas(true)">重试</button>
    </p>

    <section v-if="loading && !dramas.length" class="grid">
      <div v-for="i in 4" :key="i" class="card">
        <div class="skeleton cover-ph"></div>
        <div class="skeleton line" style="width: 72%"></div>
        <div class="skeleton line" style="width: 44%"></div>
      </div>
    </section>

    <section v-else class="grid">
      <article v-for="d in dramas" :key="d.id" class="card" @click="openDrama(d.id)">
        <div class="cover">
          <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
          <span class="badge">{{ d.totalEpisodes }} 集全</span>
          <div class="shade"></div>
          <p class="heat">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M12 2s4.5 4.2 4.5 8.2c0 1.4-.6 2.4-1.5 3 .3-2-.6-3.6-1.8-4.8.2 2.4-1 4-2.4 5.2-1 .9-1.8 2-1.8 3.4 0 2 1.6 3.6 3.9 3.6 3 0 5.1-2.3 5.1-5.4C18 8.7 12 2 12 2z" />
            </svg>
            {{ heatLabel(d.heat) }}
          </p>
        </div>
        <h2 class="title">{{ d.title }}</h2>
        <p class="sub">{{ d.subtitle || '易宸短剧出品' }}</p>
      </article>
    </section>

    <div v-if="!loading && !dramas.length && !error" class="empty">
      <div class="empty-icon">🎬</div>
      <p>这个分类还没有剧</p>
      <button class="btn btn-ghost" @click="pickCategory(undefined)">看看推荐</button>
    </div>

    <button v-if="hasMore" class="more" :disabled="loading" @click="loadDramas(false)">
      {{ loading ? '加载中…' : '加载更多' }}
    </button>
    <p v-else-if="dramas.length" class="end">已经到底啦</p>
  </main>
</template>

<style scoped>
.home {
  padding: 0 14px 28px;
}

.top {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 14px 0 10px;
  background: linear-gradient(180deg, var(--bg) 72%, rgba(8, 8, 10, 0));
}

.brand {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.logo {
  font-size: 21px;
  font-weight: 800;
  letter-spacing: 2px;
  background: linear-gradient(120deg, #fff, #ff8fa3 70%, #ff2d55);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.slogan {
  font-size: 11px;
  color: var(--muted);
  letter-spacing: 0.3px;
}

.avatar {
  min-width: 44px;
  height: 30px;
  padding: 0 12px;
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--text-2);
  font-size: 12px;
  border: 1px solid var(--line);
}

.avatar.on {
  border-color: rgba(255, 45, 85, 0.4);
  color: #fff;
  background: var(--accent-soft);
}

.search-entry {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  height: 38px;
  margin: 2px 0 10px;
  padding: 0 14px;
  border: 1px solid var(--line);
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--muted);
  font-size: 13px;
  text-align: left;
}

.search-entry:active {
  background: var(--surface);
}

.search-entry svg {
  width: 16px;
  height: 16px;
  fill: none;
  stroke: currentColor;
  stroke-width: 2;
  stroke-linecap: round;
  stroke-linejoin: round;
  flex: none;
}

.cats {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  padding: 2px 0 12px;
  scrollbar-width: none;
}

.chip {
  flex: 0 0 auto;
  height: 32px;
  padding: 0 15px;
  border-radius: 999px;
  background: var(--surface);
  color: var(--text-2);
  font-size: 13px;
  border: 1px solid var(--line);
  transition: all 0.18s ease;
}

.chip.on {
  background: #fff;
  color: #0b0b0e;
  border-color: #fff;
  font-weight: 600;
}

.sorts {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 2px 2px 12px;
  font-size: 13px;
  color: var(--muted);
}

.sorts button {
  color: var(--muted);
  font-size: 13px;
  transition: color 0.18s ease;
}

.sorts button.on {
  color: #fff;
  font-weight: 600;
}

.dot {
  color: var(--line-strong);
}

.count {
  margin-left: auto;
  font-size: 11px;
  color: var(--muted);
}

.grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 14px 12px;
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
  transition: transform 0.22s ease;
}

.card:active .cover {
  transform: scale(0.975);
}

.shade {
  position: absolute;
  inset: auto 0 0 0;
  height: 46%;
  background: linear-gradient(180deg, transparent, rgba(0, 0, 0, 0.72));
}

.badge {
  position: absolute;
  top: 8px;
  left: 8px;
  padding: 3px 7px;
  border-radius: 6px;
  font-size: 10px;
  font-weight: 600;
  color: #fff;
  background: rgba(0, 0, 0, 0.55);
  backdrop-filter: blur(6px);
}

.heat {
  position: absolute;
  left: 9px;
  bottom: 8px;
  display: flex;
  align-items: center;
  gap: 3px;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
}

.heat svg {
  width: 12px;
  height: 12px;
  fill: var(--gold);
}

.title {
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
  padding: 64px 20px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.empty-icon {
  font-size: 34px;
  opacity: 0.7;
}

.more {
  display: block;
  width: 100%;
  height: 44px;
  margin-top: 20px;
  border-radius: 999px;
  background: var(--surface);
  border: 1px solid var(--line);
  color: var(--text-2);
  font-size: 13px;
}

.end {
  margin-top: 22px;
  text-align: center;
  font-size: 11px;
  color: var(--muted);
  letter-spacing: 0.5px;
}
</style>