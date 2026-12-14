<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listDramas, searchDramas } from '../api/content'
import { useSearch } from '../composables/useSearch'
import type { DramaBrief } from '../api/types'
import PosterCover from '../components/PosterCover.vue'
import HeatTag from '../components/HeatTag.vue'
import { clearSearchHistory, pushSearchHistory, readSearchHistory } from '../utils/searchHistory'

const router = useRouter()
const route = useRoute()
const input = ref<HTMLInputElement | null>(null)

const state = useSearch({
  search: (kw, page, size) => searchDramas({ keyword: kw, page, size }),
  // 把关键词写进 URL：从详情页返回时能原地恢复结果，而不是回到空白页
  onSettled: (kw) => {
    const current = typeof route.query.keyword === 'string' ? route.query.keyword : ''
    if (current !== kw) void router.replace({ path: '/search', query: { keyword: kw } })
  }
})

const hot = ref<DramaBrief[]>([])
const hotLoading = ref(false)
const history = ref(readSearchHistory())

/** 只有用户明确要搜（回车 / 点历史 / 点结果）才记，防抖自动搜的中间态不进历史 */
function remember(kw: string) {
  history.value = pushSearchHistory(kw, history.value)
}

function submitSearch() {
  remember(state.keyword.value)
  void state.submit()
}

function applyHistory(kw: string) {
  state.keyword.value = kw
  remember(kw)
  void state.submit()
}

function clearRecent() {
  clearSearchHistory()
  history.value = []
  focusInput()
}

async function loadHot() {
  hotLoading.value = true
  try {
    const page = await listDramas({ sort: 'hot', size: 6, page: 1 })
    hot.value = page.list
  } catch {
    hot.value = []
  } finally {
    hotLoading.value = false
  }
}

function focusInput() {
  void nextTick(() => input.value?.focus())
}

function goBack() {
  if (window.history.length > 1) router.back()
  else void router.replace('/')
}

function openDrama(id: number) {
  // 点进结果说明这次搜索有用，记下来
  remember(state.keyword.value)
  void router.push(`/drama/${id}`)
}

function clearKeyword() {
  state.clear()
  void router.replace({ path: '/search' })
  focusInput()
}

function retry() {
  void state.submit()
}

function loadMore() {
  void state.more()
}

onMounted(() => {
  const kw = typeof route.query.keyword === 'string' ? route.query.keyword : ''
  if (kw) {
    state.keyword.value = kw
    void state.submit()
  } else {
    void loadHot()
    focusInput()
  }
})

// 关键词被清空（点 × 或全删）时补回「大家都在看」，否则只剩一片空白
watch(
  () => state.keyword.value,
  (value) => {
    if (!value.trim() && !hot.value.length && !hotLoading.value) void loadHot()
  }
)

onBeforeUnmount(() => {
  state.dispose()
})
</script>

<template>
  <main class="search">
    <header class="bar">
      <button class="back tap" aria-label="返回" @click="goBack">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M15 5 8 12l7 7" />
        </svg>
      </button>
      <label class="field">
        <svg class="icon" viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="11" cy="11" r="6.5" />
          <path d="M16 16l4.5 4.5" />
        </svg>
        <input
          ref="input"
          v-model="state.keyword.value"
          type="search"
          inputmode="search"
          maxlength="30"
          enterkeyhint="search"
          placeholder="搜剧名 / 关键词"
          aria-label="搜索剧集"
          @input="state.onInput()"
          @keyup.enter="submitSearch()"
        />
        <button v-if="state.keyword.value" class="clear tap" aria-label="清空" @click="clearKeyword">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M6 6l12 12M18 6L6 18" />
          </svg>
        </button>
      </label>
    </header>

    <section v-if="!state.keyword.value && history.length" class="recent">
      <div class="recent-head">
        <p class="section-title">最近搜索</p>
        <button class="clear-recent tap" @click="clearRecent">清空</button>
      </div>
      <div class="recent-chips">
        <button v-for="kw in history" :key="kw" class="recent-chip tap" @click="applyHistory(kw)">
          {{ kw }}
        </button>
      </div>
    </section>

    <p v-if="!state.searched.value && !state.keyword.value" class="section-title">大家都在看</p>

    <!-- 初始态：热门推荐 -->
    <section v-if="!state.keyword.value" class="grid">
      <div v-for="i in hotLoading ? 4 : 0" :key="`sk-${i}`" class="card">
        <div class="skeleton cover-ph"></div>
        <div class="skeleton line" style="width: 70%"></div>
      </div>
      <article v-for="d in hot" :key="d.id" class="card" @click="openDrama(d.id)">
        <div class="cover">
          <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
          <span class="badge">{{ d.totalEpisodes }} 集全</span>
          <HeatTag class="heat" :value="d.heat" />
        </div>
        <h2 class="title">{{ d.title }}</h2>
        <p class="sub">{{ d.subtitle || '易宸短剧出品' }}</p>
      </article>
      <p v-if="!hotLoading && !hot.length" class="state">暂时没有推荐剧</p>
    </section>

    <!-- 搜索结果 -->
    <template v-else>
      <p v-if="state.error.value" class="state">
        {{ state.error.value }}
        <button class="retry tap" @click="retry">重试</button>
      </p>

      <template v-else>
        <p v-if="state.searched.value && state.total.value > 0" class="count">找到 {{ state.total.value }} 部</p>

        <section v-if="state.loading.value && !state.results.value.length" class="grid">
          <div v-for="i in 4" :key="`rsk-${i}`" class="card">
            <div class="skeleton cover-ph"></div>
            <div class="skeleton line" style="width: 70%"></div>
          </div>
        </section>

        <section v-else class="grid">
          <article v-for="d in state.results.value" :key="d.id" class="card" @click="openDrama(d.id)">
            <div class="cover">
              <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
              <span class="badge">{{ d.totalEpisodes }} 集全</span>
              <HeatTag class="heat" :value="d.heat" />
            </div>
            <h2 class="title">{{ d.title }}</h2>
            <p class="sub">{{ d.subtitle || '易宸短剧出品' }}</p>
          </article>
        </section>

        <div v-if="!state.loading.value && state.searched.value && !state.results.value.length" class="empty">
          <div class="empty-icon">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <circle cx="10.8" cy="10.8" r="6.4" fill="none" stroke="currentColor" stroke-width="1.7" />
              <path d="M15.6 15.6l4.4 4.4" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" />
            </svg>
          </div>
          <p>没有找到「{{ state.keyword.value.trim() }}」</p>
          <p class="empty-hint">换个剧名试试，或者看看大家在看什么</p>
          <button class="btn btn-ghost" @click="clearKeyword">看看大家都在看</button>
        </div>

        <button
          v-if="state.hasMore() && !state.loading.value"
          class="more tap"
          @click="loadMore"
        >
          加载更多
        </button>
        <p v-else-if="!state.loading.value && state.results.value.length" class="end">已经到底啦</p>
      </template>
    </template>
  </main>
</template>

<style scoped>
.search {
  min-height: 100vh;
  padding: 0 14px 28px;
}

.bar {
  position: sticky;
  top: 0;
  z-index: 20;
  display: flex;
  align-items: center;
  gap: 8px;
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

.back svg,
.icon,
.clear svg {
  fill: none;
  stroke: currentColor;
  stroke-width: 2;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.back svg {
  width: 18px;
  height: 18px;
}

.field {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  height: 40px;
  padding: 0 12px;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: var(--radius-pill);
  transition:
    border-color var(--dur) var(--ease-out),
    box-shadow var(--dur) var(--ease-out);
}

.field:focus-within {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

.icon {
  width: 17px;
  height: 17px;
  color: var(--muted);
  flex: none;
}

.field input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: none;
  background: none;
  color: var(--text);
  font-size: 15px;
  outline: none;
  appearance: none;
}

.field input::placeholder {
  color: var(--muted);
}

.field input::-webkit-search-cancel-button {
  display: none;
}

.clear {
  display: grid;
  place-items: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: var(--line-strong);
  color: var(--text-2);
  flex: none;
}

.clear svg {
  width: 12px;
  height: 12px;
}

.section-title {
  margin: 6px 0 12px;
  font-size: 15px;
  font-weight: 700;
}

.recent {
  margin-bottom: 8px;
}

.recent-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.recent-head .section-title {
  margin-bottom: 10px;
}

.clear-recent {
  padding: 2px 4px;
  font-size: 12px;
  color: var(--muted);
}


.recent-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-bottom: 18px;
}

.recent-chip {
  max-width: 46vw;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 7px 14px;
  border-radius: var(--radius-pill);
  background: var(--surface);
  border: 1px solid var(--line);
  font-size: 13px;
  color: var(--text);
}

.count {
  margin: 2px 0 12px;
  font-size: 12px;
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

/* 与首页同款：胶囊、10px、玻璃底（P14-02） */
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
  left: 8px;
  bottom: 7px;
  text-shadow: 0 1px 6px rgba(0, 0, 0, 0.6);
}

.heat svg {
  width: 12px;
  height: 12px;
}

.title {
  margin-top: 9px;
  font-size: 14px;
  font-weight: 600;
  line-height: 1.35;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sub {
  margin-top: 3px;
  font-size: 11px;
  line-height: 1.3;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.state {
  padding: 18px 0;
  font-size: 13px;
  color: var(--text-2);
  text-align: center;
}

.retry {
  margin-left: 8px;
  color: var(--accent);
  font-weight: 600;
}

.empty {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding: 56px 0 20px;
  text-align: center;
}

.empty-icon {
  width: 44px;
  height: 44px;
  color: var(--ink-ghost);
}

.empty-icon svg {
  width: 100%;
  height: 100%;
}

.empty p {
  font-size: 14px;
}

.empty-hint {
  font-size: 12px;
  color: var(--muted);
}

.empty .btn {
  margin-top: 10px;
}

.more {
  display: block;
  width: 100%;
  height: 42px;
  margin: 18px 0 4px;
  border-radius: var(--radius-pill);
  background: var(--surface-2);
  color: var(--text-2);
  font-size: 14px;
}

.end {
  padding: 18px 0 4px;
  font-size: 12px;
  color: var(--muted);
  text-align: center;
}

.cover-ph {
  aspect-ratio: 3 / 4;
  border-radius: var(--radius-m);
}

.line {
  height: 12px;
  margin-top: 9px;
  border-radius: var(--radius-xs);
}
</style>