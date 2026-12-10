<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listCategories, listDramas } from '../api/content'
import { ApiError } from '../api/http'
import type { Category, DramaBrief } from '../api/types'
import { useAuthStore } from '../stores/auth'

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

function goLogin() {
  void router.push({ path: '/login', query: { redirect: '/' } })
}

async function doLogout() {
  await auth.logout()
}

onMounted(async () => {
  await loadCategories()
  await loadDramas(true)
})
</script>

<template>
  <main class="home">
    <header class="top">
      <div>
        <h1>易宸短剧</h1>
        <p class="sub">每天一部，下饭刚刚好</p>
      </div>
      <div class="who">
        <template v-if="auth.loggedIn">
          <span class="nick">{{ auth.user?.nickname ?? '已登录' }}</span>
          <button class="link" @click="doLogout">退出</button>
        </template>
        <button v-else class="link" @click="goLogin">登录</button>
      </div>
    </header>

    <nav class="cats">
      <button :class="{ on: categoryId === undefined }" @click="pickCategory(undefined)">全部</button>
      <button
        v-for="c in categories"
        :key="c.id"
        :class="{ on: categoryId === c.id }"
        @click="pickCategory(c.id)"
      >
        {{ c.name }}
      </button>
    </nav>

    <div class="sorts">
      <button :class="{ on: sort === 'hot' }" @click="pickSort('hot')">最热</button>
      <button :class="{ on: sort === 'new' }" @click="pickSort('new')">最新</button>
      <span class="count">{{ total }} 部</span>
    </div>

    <p v-if="error" class="error">
      {{ error }}
      <button class="link" @click="loadDramas(true)">重试</button>
    </p>

    <section class="grid">
      <article v-for="d in dramas" :key="d.id" class="card" @click="openDrama(d.id)">
        <div class="cover">
          <img v-if="d.coverUrl" :src="d.coverUrl" :alt="d.title" />
          <span v-else class="initial">{{ d.title.slice(0, 1) }}</span>
        </div>
        <h2>{{ d.title }}</h2>
        <p class="meta">{{ d.subtitle || `${d.totalEpisodes} 集` }}</p>
        <p class="heat">🔥 {{ d.heat }}</p>
      </article>
    </section>

    <p v-if="!loading && !dramas.length && !error" class="empty">这个分类还没有剧</p>

    <button v-if="hasMore" class="more" :disabled="loading" @click="loadDramas(false)">
      {{ loading ? '加载中…' : '加载更多' }}
    </button>
    <p v-else-if="dramas.length" class="end">没有更多了</p>
  </main>
</template>

<style scoped>
.home {
  min-height: 100vh;
  padding: 20px 16px 40px;
  box-sizing: border-box;
}

.top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
}

h1 {
  margin: 0;
  font-size: 22px;
  letter-spacing: 1px;
}

.sub {
  margin: 4px 0 0;
  color: #8a8a92;
  font-size: 12px;
}

.who {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: #cfcfd6;
}

.nick {
  max-width: 96px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.link {
  border: none;
  background: none;
  color: #6ea8fe;
  font-size: 13px;
  padding: 0;
}

.cats {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  margin: 18px 0 12px;
  padding-bottom: 4px;
}

.cats button,
.sorts button {
  flex: none;
  padding: 7px 14px;
  border-radius: 999px;
  border: 1px solid #2e2e34;
  background: transparent;
  color: #cfcfd6;
  font-size: 13px;
}

.cats button.on,
.sorts button.on {
  border-color: #ff5f6d;
  background: rgba(255, 95, 109, 0.14);
  color: #ff8a93;
}

.sorts {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
}

.sorts button {
  padding: 5px 12px;
  font-size: 12px;
}

.count {
  margin-left: auto;
  color: #6f6f78;
  font-size: 12px;
}

.grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 14px;
}

.card h2 {
  margin: 8px 0 2px;
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cover {
  position: relative;
  aspect-ratio: 3 / 4;
  border-radius: 10px;
  overflow: hidden;
  background: linear-gradient(160deg, #2b2b33, #17171b);
  display: flex;
  align-items: center;
  justify-content: center;
}

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.initial {
  font-size: 34px;
  color: #4a4a55;
}

.meta {
  margin: 0;
  color: #8a8a92;
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.heat {
  margin: 4px 0 0;
  color: #6f6f78;
  font-size: 12px;
}

.error,
.empty,
.end {
  text-align: center;
  color: #8a8a92;
  font-size: 13px;
  padding: 20px 0;
}

.more {
  width: 100%;
  margin-top: 20px;
  padding: 12px;
  border-radius: 10px;
  border: 1px solid #2e2e34;
  background: transparent;
  color: #cfcfd6;
  font-size: 14px;
}
</style>