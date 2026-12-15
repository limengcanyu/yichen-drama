<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listCategories, listDramas } from '../api/content'
import { ApiError } from '../api/http'
import { fetchHistory } from '../api/playback'
import type { Category, DramaBrief, HistoryItem } from '../api/types'
import { useAuthStore } from '../stores/auth'
import PosterCover from '../components/PosterCover.vue'
import HeatTag from '../components/HeatTag.vue'
import CollectionRail from '../components/CollectionRail.vue'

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
const resume = ref<HistoryItem | null>(null)

const hasMore = computed(() => dramas.value.length < total.value)

/**
 * 继续观看只占一条：最近一次没看完的；最近几部都看完了就退化成「已看完 · 重看」。
 * 首页是发现页，铺一列历史会把推荐流挤下去（P9-03 D-01/D-03/D-04）。
 */
async function loadResume() {
  if (!auth.loggedIn) {
    resume.value = null
    return
  }
  try {
    const page = await auth.withAuth((token) => fetchHistory(token, 1, 5))
    const items = page.list ?? []
    resume.value = items.find((i) => !i.finished) ?? items[0] ?? null
  } catch {
    // 附属卡片失败就整块不出现，不在首页正文里报错
    resume.value = null
  }
}

function resumeHint(item: HistoryItem) {
  if (item.finished) return '已看完 · 重看'
  return `看到第 ${item.episodeNo} 集 · 已看 ${Math.min(99, Math.max(1, item.percent))}%`
}

function openResume() {
  const item = resume.value
  if (!item) return
  void router.push(`/play/${item.dramaId}/${item.episodeNo}`)
}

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
  void loadResume()
})
</script>

<template>
  <main class="home">
    <header class="top">
      <div class="brand">
        <span class="logo">易宸</span>
        <span class="slogan">每天一部，下饭刚刚好</span>
      </div>
      <button
        class="avatar"
        :class="{ on: auth.loggedIn }"
        :aria-label="auth.loggedIn ? '我的' : '登录'"
        @click="openMe"
      >
        <svg v-if="auth.loggedIn" viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="8.5" r="3.6" fill="none" stroke="currentColor" stroke-width="1.7" />
          <path
            d="M5.4 19.2a6.8 6.8 0 0 1 13.2 0"
            fill="none"
            stroke="currentColor"
            stroke-width="1.7"
            stroke-linecap="round"
          />
        </svg>
        <span v-else>登录</span>
      </button>
    </header>

    <button class="search-entry" aria-label="搜索剧集" @click="openSearch">
      <svg viewBox="0 0 24 24" aria-hidden="true">
        <circle cx="11" cy="11" r="6.5" />
        <path d="M16 16l4.5 4.5" />
      </svg>
      <span>搜剧名 / 关键词</span>
    </button>

    <button v-if="resume" class="resume" @click="openResume">
      <div class="resume-cover">
        <PosterCover :drama-id="resume.dramaId" :title="resume.title" :cover-url="resume.coverUrl" ratio="3:4" />
      </div>
      <div class="resume-body">
        <p class="resume-label">继续观看</p>
        <h2>{{ resume.title }}</h2>
        <p class="resume-hint">{{ resumeHint(resume) }}</p>
        <div class="resume-bar"><span :style="{ width: `${resume.finished ? 100 : Math.min(99, Math.max(1, resume.percent))}%` }"></span></div>
      </div>
      <span class="resume-play" aria-hidden="true">
        <svg viewBox="0 0 24 24"><path d="M9 5.5v13l10-6.5z" fill="currentColor" /></svg>
      </span>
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

    <CollectionRail />

    <div class="sorts">
      <button :class="{ on: sort === 'hot' }" @click="pickSort('hot')">最热</button>
      <span class="dot">·</span>
      <button :class="{ on: sort === 'new' }" @click="pickSort('new')">最新</button>
      <span v-if="!error" class="count">{{ total }} 部</span>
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
      <article v-for="d in dramas" :key="d.id" class="card tap" @click="openDrama(d.id)">
        <div class="cover">
          <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
          <span class="badge">{{ d.totalEpisodes }} 集全</span>
          <HeatTag class="heat" :value="d.heat" />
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
  background: var(--head-bg);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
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
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 44px;
  height: 30px;
  padding: 0 12px;
  border-radius: 999px;
  background: var(--surface-2);
  color: var(--text-2);
  font-size: 12px;
  border: 1px solid var(--line);
}

/* 昵称是手机号自动生成的「用户0003」，截后两位会变成「03」这种谁也看不懂的东西，
   所以登录后只画一个人形，昵称留给「我的」页去显示 */
.avatar svg {
  width: 15px;
  height: 15px;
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
  /* 渐隐落在留白上，首尾 chip 不被裁 */
  padding-left: 12px;
  padding-right: 12px;
  margin-left: -12px;
  margin-right: -12px;
  mask-image: var(--edge-fade);
  -webkit-mask-image: var(--edge-fade);
}

/* 继续观看：搜索框与分类之间的一条宽卡，不跟下面的推荐网格抢注意力 */
.resume {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  margin: 0 0 12px;
  padding: 10px;
  border: 1px solid var(--line);
  border-radius: var(--radius-m);
  background: linear-gradient(120deg, rgba(255, 45, 85, 0.16), rgba(255, 192, 70, 0.08) 60%, var(--surface));
  text-align: left;
  transition: transform 0.15s ease;
}

.resume:active {
  transform: scale(0.985);
}

.resume-cover {
  flex: 0 0 56px;
  width: 56px;
  border-radius: 8px;
  overflow: hidden;
}

.resume-body {
  flex: 1;
  min-width: 0;
}

.resume-label {
  font-size: 10px;
  letter-spacing: 1px;
  color: var(--gold);
}

.resume-body h2 {
  margin: 2px 0 3px;
  font-size: 15px;
  font-weight: 700;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.resume-hint {
  font-size: 11px;
  color: var(--muted);
}

.resume-bar {
  margin-top: 6px;
  height: 3px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.1);
  overflow: hidden;
}

.resume-bar span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--accent);
}

.resume-play {
  flex: 0 0 34px;
  width: 34px;
  height: 34px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  color: #fff;
  background: var(--accent);
}

.resume-play svg {
  width: 18px;
  height: 18px;
  margin-left: 2px;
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
  background: var(--accent-grad);
  color: #fff;
  border-color: transparent;
  font-weight: 600;
  box-shadow: 0 6px 18px rgba(255, 45, 85, 0.28);
}

.sorts {
  display: flex;
  align-items: center;
  gap: 8px;
  /* 底部多留 6px 给选中项的下划线，否则会压到第一行卡片 */
  padding: 2px 2px 18px;
  font-size: 13px;
  color: var(--muted);
}

.sorts button {
  position: relative;
  /* 单行 13px 字只有 20 来像素高，加点上下的点按余量 */
  padding: 6px 2px;
  color: var(--muted);
  font-size: 13px;
  transition: color 0.18s ease;
}

.sorts button.on {
  color: #fff;
  font-weight: 600;
}

/* 只有字重和颜色时，这一排看着像静态文案而不是可切换的排序；
   补一条 2px 的短下划线，给「当前在哪个排序」一个形状上的落点 */
.sorts button.on::after {
  content: '';
  position: absolute;
  left: 2px;
  right: 2px;
  bottom: 0;
  height: 2px;
  border-radius: 2px;
  background: var(--accent-grad);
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