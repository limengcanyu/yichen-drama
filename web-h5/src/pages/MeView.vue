<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '../api/http'
import { fetchFavorites, toggleFavorite } from '../api/favorite'
import { fetchHistory } from '../api/playback'
import { fetchAccount } from '../api/wallet'
import type { FavoriteItem, HistoryItem } from '../api/types'
import { useAuthStore } from '../stores/auth'
import { APP_META } from '../content/about'
import PosterCover from '../components/PosterCover.vue'

const router = useRouter()
const auth = useAuthStore()

const tab = ref<'history' | 'favorites'>('history')

const history = ref<HistoryItem[]>([])
const loading = ref(true)
const error = ref('')
const histPage = ref(1)
const histTotal = ref(0)
const histMoreLoading = ref(false)

const favorites = ref<FavoriteItem[]>([])
const favTotal = ref(0)
const favLoading = ref(false)
const favLoaded = ref(false)
const favError = ref('')
const favHint = ref('')
const balance = ref<number | null>(null)

const maskedPhone = computed(() => {
  const phone = auth.user?.phone ?? ''
  if (phone.length !== 11) return ''
  return `${phone.slice(0, 3)}****${phone.slice(7)}`
})

const initial = computed(() => (auth.user?.nickname ?? '易').slice(-2))

async function load() {
  if (!auth.loggedIn) {
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  try {
    const page = await auth.withAuth((token) => fetchHistory(token, 1, 20))
    history.value = page.list
    histPage.value = 1
    histTotal.value = page.total
    void loadBalance()
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '加载失败'
  } finally {
    loading.value = false
  }
}

/** 翻页可能碰上期间新产生的记录导致错位，按集去重，同一条只留第一份 */
async function loadMoreHistory() {
  if (histMoreLoading.value) return
  histMoreLoading.value = true
  try {
    const next = histPage.value + 1
    const page = await auth.withAuth((token) => fetchHistory(token, next, 20))
    const seen = new Set(history.value.map((item) => `${item.dramaId}-${item.episodeNo}`))
    const merged = [...history.value]
    for (const item of page.list) {
      const key = `${item.dramaId}-${item.episodeNo}`
      if (seen.has(key)) continue
      seen.add(key)
      merged.push(item)
    }
    history.value = merged
    histPage.value = next
    histTotal.value = page.total
  } catch {
    // 翻页失败保留已加载的内容，按钮回到可点状态
  } finally {
    histMoreLoading.value = false
  }
}

async function loadBalance() {
  if (!auth.loggedIn) return
  try {
    const account = await auth.withAuth((token) => fetchAccount(token))
    balance.value = account.balance
  } catch {
    balance.value = null
  }
}

async function loadFavorites() {
  if (favLoading.value) return
  favLoading.value = true
  favError.value = ''
  try {
    const page = await auth.withAuth((token) => fetchFavorites(token, 1, 50))
    favorites.value = page.list
    favTotal.value = page.total
    favLoaded.value = true
  } catch (e) {
    favError.value = e instanceof ApiError ? e.message : '加载失败'
  } finally {
    favLoading.value = false
  }
}

function switchTab(next: 'history' | 'favorites') {
  tab.value = next
  // 拉过就不再拉；失败过允许重试
  if (next === 'favorites' && !favLoaded.value && !favLoading.value) {
    void loadFavorites()
  }
}

/** 网格卡片上直接取关：乐观移除，失败整块回滚 */
async function unfavorite(item: FavoriteItem) {
  if (favLoading.value) return
  const snapshot = favorites.value.slice()
  const snapshotTotal = favTotal.value
  favorites.value = favorites.value.filter((f) => f.dramaId !== item.dramaId)
  favTotal.value = Math.max(0, favTotal.value - 1)
  favHint.value = ''
  try {
    const result = await auth.withAuth((token) => toggleFavorite(token, item.dramaId, false))
    favTotal.value = result.total
  } catch (e) {
    favorites.value = snapshot
    favTotal.value = snapshotTotal
    favHint.value = e instanceof ApiError ? e.message : '操作失败，请重试'
  }
}

function openFavorite(item: FavoriteItem) {
  void router.push(`/drama/${item.dramaId}`)
}

function open(item: HistoryItem) {
  void router.push(`/play/${item.dramaId}/${item.episodeNo}`)
}

function goLogin() {
  void router.push({ path: '/login', query: { redirect: '/me' } })
}

async function logout() {
  await auth.logout()
  history.value = []
  favorites.value = []
  favTotal.value = 0
  favLoaded.value = false
  void router.push('/')
}

function timeAgo(ts: number) {
  const diff = Date.now() - ts
  const min = Math.floor(diff / 60000)
  if (min < 1) return '刚刚'
  if (min < 60) return `${min} 分钟前`
  const hour = Math.floor(min / 60)
  if (hour < 24) return `${hour} 小时前`
  const day = Math.floor(hour / 24)
  if (day < 30) return `${day} 天前`
  return new Date(ts).toLocaleDateString('zh-CN')
}

onMounted(load)
</script>

<template>
  <main class="me">
    <section v-if="auth.loggedIn" class="profile">
      <div class="avatar">{{ initial }}</div>
      <div class="who">
        <p class="nick">{{ auth.user?.nickname ?? '易宸用户' }}</p>
        <p class="phone">{{ maskedPhone }}</p>
      </div>
      <button class="logout" @click="logout">退出</button>
    </section>

    <section v-else class="guest">
      <div class="avatar guest-avatar">?</div>
      <p class="guest-title">登录后记录观看进度</p>
      <p class="guest-sub">换设备也能接着看，追剧不掉线</p>
      <button class="btn btn-primary" @click="goLogin">手机号登录</button>
    </section>

    <template v-if="auth.loggedIn">
      <button class="wallet-card" @click="router.push('/wallet')">
        <span class="wallet-icon">🪙</span>
        <span class="wallet-main">
          <span class="wallet-label">我的金币</span>
          <span class="wallet-sub">解锁剧集，永久可看</span>
        </span>
        <span class="wallet-value">{{ balance ?? '—' }}</span>
        <span class="wallet-arrow">›</span>
      </button>

      <div class="tabs" role="tablist">
        <button
          class="tab"
          :class="{ active: tab === 'history' }"
          role="tab"
          :aria-selected="tab === 'history'"
          @click="switchTab('history')"
        >
          观看历史<span v-if="history.length" class="tab-count">{{ history.length }}</span>
        </button>
        <button
          class="tab"
          :class="{ active: tab === 'favorites' }"
          role="tab"
          :aria-selected="tab === 'favorites'"
          @click="switchTab('favorites')"
        >
          我的追剧<span v-if="favTotal" class="tab-count">{{ favTotal }}</span>
        </button>
      </div>

      <div v-if="tab === 'history' && loading" class="list">
        <div v-for="i in 3" :key="i" class="item">
          <div class="skeleton thumb"></div>
          <div class="info">
            <div class="skeleton line" style="width: 60%"></div>
            <div class="skeleton line" style="width: 38%; height: 10px"></div>
          </div>
        </div>
      </div>

      <p v-else-if="tab === 'history' && error" class="state">
        {{ error }}
        <button class="retry" @click="load">重试</button>
      </p>

      <div v-else-if="tab === 'history' && history.length" class="list">
        <button v-for="item in history" :key="`${item.dramaId}-${item.episodeNo}`" class="item" @click="open(item)">
          <div class="thumb">
            <PosterCover :drama-id="item.dramaId" :title="item.title" :cover-url="item.coverUrl" ratio="3:4" />
          </div>
          <div class="info">
            <p class="title">{{ item.title }}</p>
            <p class="sub">
              第 {{ item.episodeNo }} 集 · {{ item.finished ? '已看完' : `看到 ${Math.floor(item.positionSec / 60)}:${String(item.positionSec % 60).padStart(2, '0')}` }}
            </p>
            <div class="progress">
              <span :style="{ width: `${item.finished ? 100 : Math.max(item.percent, 3)}%` }"></span>
            </div>
            <p class="time">{{ timeAgo(item.watchedAt) }}</p>
          </div>
          <span class="play">
            <svg viewBox="0 0 24 24"><path d="M9 6v12l9-6z" fill="currentColor" /></svg>
          </span>
        </button>
        <button
          v-if="history.length < histTotal"
          class="more"
          :disabled="histMoreLoading"
          @click="loadMoreHistory"
        >
          {{ histMoreLoading ? '加载中…' : '加载更多' }}
        </button>
        <p v-else class="end">已经到底啦</p>
      </div>

      <div v-else-if="tab === 'history'" class="empty">
        <div class="empty-icon">🍿</div>
        <p>还没有观看记录</p>
        <button class="btn btn-ghost" @click="router.push('/')">去挑一部</button>
      </div>

      <div v-else class="fav-wrap">
        <p v-if="favHint" class="fav-hint">{{ favHint }}</p>

        <div v-if="favLoading && !favLoaded" class="fav-grid">
          <div v-for="i in 4" :key="i" class="fav-card">
            <div class="skeleton fav-cover"></div>
            <div class="skeleton line" style="width: 70%"></div>
            <div class="skeleton line" style="width: 45%; height: 10px"></div>
          </div>
        </div>

        <p v-else-if="favError" class="state">
          {{ favError }}
          <button class="retry" @click="loadFavorites">重试</button>
        </p>

        <div v-else-if="favorites.length" class="fav-grid">
          <div v-for="item in favorites" :key="item.dramaId" class="fav-card">
            <button class="fav-main" @click="openFavorite(item)">
              <div class="fav-cover">
                <PosterCover
                  :drama-id="item.dramaId"
                  :title="item.title"
                  :cover-url="item.coverUrl"
                  ratio="3:4"
                />
              </div>
              <p class="fav-title">{{ item.title }}</p>
              <p class="fav-sub">全 {{ item.totalEpisodes }} 集</p>
            </button>
            <button class="fav-chip" title="取消追剧" @click="unfavorite(item)">已追剧</button>
          </div>
        </div>

        <div v-else class="empty">
          <div class="empty-icon">🔖</div>
          <p>还没有追剧，去挑一部吧</p>
          <button class="btn btn-ghost" @click="router.push('/')">去逛逛</button>
        </div>
      </div>
    </template>

    <div class="legal-links">
      <button @click="router.push('/about')">关于易宸</button>
      <i>·</i>
      <button @click="router.push('/policy/terms')">用户协议</button>
      <i>·</i>
      <button @click="router.push('/policy/privacy')">隐私政策</button>
    </div>

    <p class="footer">{{ APP_META.name }} · v{{ APP_META.version }} {{ APP_META.buildLabel }}</p>
  </main>
</template>

<style scoped>
.wallet-card {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  margin-top: 12px;
  padding: 14px 16px;
  border-radius: var(--radius-m);
  background: linear-gradient(120deg, rgba(255, 192, 70, 0.14), var(--surface));
  border: 1px solid rgba(255, 192, 70, 0.22);
  text-align: left;
}

.wallet-icon {
  font-size: 18px;
}

.wallet-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex: 1;
  min-width: 0;
}

.wallet-label {
  font-size: 14px;
  font-weight: 600;
}

.wallet-sub {
  font-size: 11px;
  color: var(--muted);
}

.wallet-value {
  font-size: 20px;
  font-weight: 800;
  color: var(--gold);
  font-variant-numeric: tabular-nums;
}

.wallet-arrow {
  font-size: 18px;
  color: var(--muted);
}

.me {
  padding: 22px 16px 30px;
}

.profile {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 18px;
  border-radius: var(--radius-l);
  background: linear-gradient(135deg, rgba(255, 45, 85, 0.16), var(--surface));
  border: 1px solid var(--line);
}

.avatar {
  width: 54px;
  height: 54px;
  flex: 0 0 auto;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 16px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, #ff3b5c, #b3163c);
  box-shadow: 0 8px 20px rgba(255, 45, 85, 0.28);
}

.who {
  flex: 1;
  min-width: 0;
}

.nick {
  font-size: 17px;
  font-weight: 700;
}

.phone {
  margin-top: 3px;
  font-size: 12px;
  color: var(--muted);
  letter-spacing: 0.5px;
}

.logout {
  flex: 0 0 auto;
  padding: 7px 14px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--text-2);
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid var(--line);
}

.guest {
  padding: 30px 20px;
  border-radius: var(--radius-l);
  text-align: center;
  background: var(--surface);
  border: 1px solid var(--line);
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.guest-avatar {
  background: var(--surface-2);
  color: var(--muted);
  box-shadow: none;
  margin-bottom: 6px;
}

.guest-title {
  font-size: 16px;
  font-weight: 700;
}

.guest-sub {
  font-size: 12px;
  color: var(--muted);
  margin-bottom: 8px;
}

.tabs {
  display: flex;
  gap: 8px;
  margin: 24px 0 14px;
}

.tab {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 34px;
  padding: 0 15px;
  border-radius: 999px;
  font-size: 14px;
  color: var(--muted);
  background: var(--surface);
  border: 1px solid var(--line);
}

.tab.active {
  color: var(--text);
  font-weight: 700;
  background: rgba(255, 255, 255, 0.1);
  border-color: rgba(255, 255, 255, 0.2);
}

.tab-count {
  font-size: 11px;
  color: var(--muted);
}

.tab.active .tab-count {
  color: var(--text-2);
}

.fav-wrap {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.fav-hint {
  padding: 9px 12px;
  border-radius: var(--radius-s);
  background: var(--accent-soft);
  border: 1px solid rgba(255, 45, 85, 0.24);
  color: #ffb3c1;
  font-size: 12px;
}

.fav-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.fav-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.fav-main {
  text-align: left;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.fav-cover {
  border-radius: var(--radius-m);
  overflow: hidden;
  aspect-ratio: 3 / 4;
}

.fav-title {
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.fav-sub {
  font-size: 11px;
  color: var(--muted);
}

.fav-chip {
  position: absolute;
  top: 8px;
  right: 8px;
  height: 22px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 11px;
  color: var(--gold);
  background: rgba(8, 8, 10, 0.72);
  border: 1px solid rgba(255, 192, 70, 0.4);
  backdrop-filter: blur(6px);
}

.list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px;
  border-radius: var(--radius-m);
  background: var(--surface);
  border: 1px solid var(--line);
  text-align: left;
  transition: transform 0.16s ease, background 0.16s ease;
}

.item:active {
  transform: scale(0.99);
  background: var(--surface-2);
}

.more {
  margin: 4px 0 2px;
  padding: 12px;
  border-radius: var(--radius-m);
  border: 1px solid var(--line);
  background: var(--surface);
  color: var(--text);
  font-size: 13px;
}

.more:active {
  background: var(--surface-2);
}

.more:disabled {
  color: var(--muted);
}

.end {
  padding: 6px 0 2px;
  text-align: center;
  font-size: 12px;
  color: var(--muted);
}

.thumb {
  width: 62px;
  flex: 0 0 auto;
}

.thumb :deep(.poster) {
  border-radius: 10px;
}

.info {
  flex: 1;
  min-width: 0;
}

.title {
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sub {
  margin-top: 4px;
  font-size: 11px;
  color: var(--muted);
}

.progress {
  margin-top: 8px;
  height: 3px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.1);
  overflow: hidden;
}

.progress span {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #ff3b5c, #ff2d55);
}

.time {
  margin-top: 6px;
  font-size: 10px;
  color: #5f5f68;
}

.play {
  flex: 0 0 auto;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  background: rgba(255, 255, 255, 0.1);
  border: 1px solid var(--line);
}

.play svg {
  width: 16px;
  height: 16px;
}

.line {
  height: 11px;
  border-radius: 6px;
  margin-bottom: 8px;
}

.thumb.skeleton {
  width: 62px;
  aspect-ratio: 3 / 4;
  border-radius: 10px;
}

.state {
  padding: 40px 0;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
}

.retry {
  margin-left: 6px;
  color: var(--accent);
}

.empty {
  padding: 50px 20px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.empty-icon {
  font-size: 30px;
  opacity: 0.7;
}

.legal-links {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  margin-top: 34px;
  font-size: 11px;
  color: var(--muted);
}

.legal-links button {
  font-size: 11px;
  color: var(--muted);
}

.legal-links i {
  font-style: normal;
  opacity: 0.5;
}

.footer {
  margin-top: 10px;
  text-align: center;
  font-size: 10px;
  color: #44444c;
  letter-spacing: 0.6px;
}
</style>