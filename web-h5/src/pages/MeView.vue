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

/** 翻页可能碰上期间新产生的记录导致错位，按剧去重（一部剧只出一条），同一部只留第一份 */
async function loadMoreHistory() {
  if (histMoreLoading.value) return
  histMoreLoading.value = true
  try {
    const next = histPage.value + 1
    const page = await auth.withAuth((token) => fetchHistory(token, next, 20))
    const seen = new Set(history.value.map((item) => item.dramaId))
    const merged = [...history.value]
    for (const item of page.list) {
      const key = item.dramaId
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
    <header class="top">
      <div class="head">
        <h1 class="title">我的</h1>
        <p class="hint">追剧、历史、金币都在这儿</p>
      </div>
    </header>

    <section v-if="auth.loggedIn" class="profile">
      <div class="avatar">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="9" r="3.4" fill="none" stroke="currentColor" stroke-width="1.6" />
          <path
            d="M5.6 19a6.8 6.8 0 0 1 12.8 0"
            fill="none"
            stroke="currentColor"
            stroke-width="1.6"
            stroke-linecap="round"
          />
        </svg>
      </div>
      <div class="who">
        <p class="nick">{{ auth.user?.nickname ?? '易宸用户' }}</p>
        <p class="phone">{{ maskedPhone }}</p>
      </div>
      <button class="logout tap" @click="logout">退出</button>
    </section>

    <section v-else class="guest">
      <div class="avatar guest-avatar">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="9" r="3.4" fill="none" stroke="currentColor" stroke-width="1.6" />
          <path
            d="M5.6 19a6.8 6.8 0 0 1 12.8 0"
            fill="none"
            stroke="currentColor"
            stroke-width="1.6"
            stroke-linecap="round"
          />
        </svg>
      </div>
      <p class="guest-title">登录后记录观看进度</p>
      <p class="guest-sub">换设备也能接着看，追剧不掉线</p>
      <button class="btn btn-primary" @click="goLogin">手机号登录</button>
    </section>

    <!-- 游客态下面是一大片空，用三行说清登录能拿到什么，比空白有说服力 -->
    <ul v-if="!auth.loggedIn" class="perks">
      <li>
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M7 4.8h10a.8.8 0 0 1 .8.8v13.5l-5.8-3.5-5.8 3.5V5.6a.8.8 0 0 1 .8-.8z" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round" />
        </svg>
        <span><b>追剧收藏</b>喜欢的剧集中一处，播完一集不用再找</span>
      </li>
      <li>
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="12" r="8" fill="none" stroke="currentColor" stroke-width="1.6" />
          <path d="M12 7.6V12l3.1 1.9" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" />
        </svg>
        <span><b>观看历史</b>看到第几秒都记着，换设备接着看</span>
      </li>
      <li>
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="12" r="8" fill="none" stroke="currentColor" stroke-width="1.6" />
          <path d="M9.8 8.6 12 11.4l2.2-2.8M12 11.4v4.4M9.9 12.6h4.2M9.9 14.4h4.2" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <span><b>金币钱包</b>解锁付费集，余额与消费明细都在这儿</span>
      </li>
    </ul>

    <template v-if="auth.loggedIn">
      <button class="wallet-card tap" @click="router.push('/wallet')">
        <span class="wallet-icon">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <circle cx="12" cy="12" r="8.2" fill="none" stroke="currentColor" stroke-width="1.7" />
            <!-- 与钱包页同一枚 ¥：原来是一竖穿两横，小尺寸下读成加号 -->
            <path
              d="M8.9 8 12 11.7 15.1 8M12 11.7v4.6M9.4 12.8h5.2M9.4 15h5.2"
              fill="none"
              stroke="currentColor"
              stroke-width="1.4"
              stroke-linecap="round"
            />
          </svg>
        </span>
        <span class="wallet-main">
          <span class="wallet-label">我的金币</span>
          <span class="wallet-sub">解锁剧集，永久可看</span>
        </span>
        <span class="wallet-value">{{ balance ?? '—' }}</span>
        <span class="wallet-arrow">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path
              d="M9.5 6l6 6-6 6"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </svg>
        </span>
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
        <button
          v-for="item in history"
          :key="item.dramaId"
          class="item tap"
          @click="open(item)"
        >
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
          class="more tap"
          :disabled="histMoreLoading"
          @click="loadMoreHistory"
        >
          {{ histMoreLoading ? '加载中…' : '加载更多' }}
        </button>
        <p v-else class="end">已经到底啦</p>
      </div>

      <div v-else-if="tab === 'history'" class="empty">
        <div class="empty-icon">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <rect
              x="3.2"
              y="5.4"
              width="17.6"
              height="13.2"
              rx="2.4"
              fill="none"
              stroke="currentColor"
              stroke-width="1.5"
            />
            <path d="M7.6 5.4v13.2M16.4 5.4v13.2" stroke="currentColor" stroke-width="1.2" />
            <circle cx="5.4" cy="8.6" r=".85" fill="currentColor" />
            <circle cx="5.4" cy="12" r=".85" fill="currentColor" />
            <circle cx="5.4" cy="15.4" r=".85" fill="currentColor" />
            <circle cx="18.6" cy="8.6" r=".85" fill="currentColor" />
            <circle cx="18.6" cy="12" r=".85" fill="currentColor" />
            <circle cx="18.6" cy="15.4" r=".85" fill="currentColor" />
          </svg>
        </div>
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
            <button class="fav-main tap" @click="openFavorite(item)">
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
          <div class="empty-icon">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path
                d="M7 4.5h10A1.5 1.5 0 0 1 18.5 6v13.4l-6.5-4.2-6.5 4.2V6A1.5 1.5 0 0 1 7 4.5z"
                fill="none"
                stroke="currentColor"
                stroke-width="1.5"
                stroke-linejoin="round"
              />
            </svg>
          </div>
          <p>还没有追剧，去挑一部吧</p>
          <button class="btn btn-ghost" @click="router.push('/')">去逛逛</button>
        </div>
      </div>
    </template>

    <footer class="foot">
      <div class="legal-links">
        <button @click="router.push('/about')">关于易宸</button>
        <i>·</i>
        <button @click="router.push('/policy/terms')">用户协议</button>
        <i>·</i>
        <button @click="router.push('/policy/privacy')">隐私政策</button>
      </div>
      <p class="footer">{{ APP_META.name }} · v{{ APP_META.version }} {{ APP_META.buildLabel }}</p>
    </footer>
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
  background: linear-gradient(120deg, var(--gold-soft), var(--surface));
  border: 1px solid rgba(255, 192, 70, 0.18);
  text-align: left;
}

.wallet-icon {
  display: flex;
  flex: 0 0 auto;
  width: 20px;
  height: 20px;
  color: var(--gold);
}

.wallet-icon svg {
  width: 100%;
  height: 100%;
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
  display: flex;
  flex: 0 0 auto;
  width: 16px;
  height: 16px;
  color: var(--muted);
}

.wallet-arrow svg {
  width: 100%;
  height: 100%;
}

.me {
  display: flex;
  flex-direction: column;
  /* 减掉底部 tabbar（56 + 安全区），让页脚落在标签栏上方而不是飘在内容后 */
  min-height: calc(100vh - 56px - var(--safe-bottom));
  padding: 0 14px 30px;
}

/* 游客态的卡片下面只剩空气：法律链接与版本号成组贴底，别一个挂中间一个沉底 */
.foot {
  margin-top: auto;
  padding-top: 24px;
}

/* 与首页/剧场/榜单同款吸顶头 */
.top {
  position: sticky;
  top: 0;
  z-index: 20;
  padding: 14px 0 10px;
  background: var(--head-bg);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
}

.head {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.title {
  font-size: 21px;
  font-weight: 800;
  letter-spacing: 1px;
}

.hint {
  font-size: 11px;
  color: var(--muted);
}

.profile {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-top: 4px;
  padding: 18px;
  border-radius: var(--radius-l);
  background: linear-gradient(135deg, var(--accent-soft), var(--surface));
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
  color: #fff;
  background: var(--accent-grad);
  box-shadow: var(--elev-2);
}

.avatar svg {
  width: 26px;
  height: 26px;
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
  border-radius: var(--radius-pill);
  font-size: 12px;
  color: var(--text-2);
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.perks {
  margin-top: 14px;
  padding: 4px 2px;
  list-style: none;
  border-radius: var(--radius-l);
  background: var(--surface-glass);
  box-shadow: inset 0 0 0 1px var(--line);
}

.perks li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  font-size: 12.5px;
  line-height: 1.5;
  color: var(--text-2);
}

.perks li + li {
  border-top: 1px solid var(--line-soft);
}

.perks svg {
  flex: 0 0 auto;
  width: 18px;
  height: 18px;
  color: var(--accent);
}

.perks b {
  margin-right: 6px;
  font-weight: 600;
  color: var(--text);
}

.guest {
  margin-top: 4px;
  padding: 28px 20px;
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

.guest-avatar svg {
  width: 26px;
  height: 26px;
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
  border-radius: var(--radius-pill);
  font-size: 14px;
  color: var(--muted);
  background: var(--surface);
  border: 1px solid var(--line);
  transition: background var(--dur) var(--ease-out), color var(--dur) var(--ease-out);
}

.tab.active {
  color: #fff;
  font-weight: 700;
  background: var(--accent-grad);
  border-color: transparent;
  box-shadow: 0 6px 16px rgba(255, 45, 85, 0.24);
}

.tab-count {
  font-size: 11px;
  color: var(--muted);
}

.tab.active .tab-count {
  color: rgba(255, 255, 255, 0.72);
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
  color: var(--accent-ink);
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
  border-radius: var(--radius-pill);
  font-size: 11px;
  color: var(--gold);
  background: var(--surface-glass);
  border: 1px solid var(--line-strong);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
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
  border-radius: var(--radius-s);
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
  border-radius: var(--radius-pill);
  background: rgba(255, 255, 255, 0.1);
  overflow: hidden;
}

.progress span {
  display: block;
  height: 100%;
  border-radius: var(--radius-pill);
  background: var(--accent-grad);
}

.time {
  margin-top: 6px;
  font-size: 10px;
  color: var(--muted);
}

.play {
  flex: 0 0 auto;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text);
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.play svg {
  width: 16px;
  height: 16px;
}

.line {
  height: 11px;
  border-radius: var(--radius-xs);
  margin-bottom: 8px;
}

.thumb.skeleton {
  width: 62px;
  aspect-ratio: 3 / 4;
  border-radius: var(--radius-s);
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
  width: 44px;
  height: 44px;
  color: var(--ink-ghost);
}

.empty-icon svg {
  width: 100%;
  height: 100%;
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
  color: var(--ink-ghost);
  letter-spacing: 0.6px;
}
</style>