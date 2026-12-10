<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '../api/http'
import { fetchHistory } from '../api/playback'
import type { HistoryItem } from '../api/types'
import { useAuthStore } from '../stores/auth'
import PosterCover from '../components/PosterCover.vue'

const router = useRouter()
const auth = useAuthStore()

const history = ref<HistoryItem[]>([])
const loading = ref(true)
const error = ref('')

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
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '加载失败'
  } finally {
    loading.value = false
  }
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
      <div class="section-head">
        <h2>最近观看</h2>
        <span v-if="history.length" class="count">{{ history.length }} 条</span>
      </div>

      <div v-if="loading" class="list">
        <div v-for="i in 3" :key="i" class="item">
          <div class="skeleton thumb"></div>
          <div class="info">
            <div class="skeleton line" style="width: 60%"></div>
            <div class="skeleton line" style="width: 38%; height: 10px"></div>
          </div>
        </div>
      </div>

      <p v-else-if="error" class="state">
        {{ error }}
        <button class="retry" @click="load">重试</button>
      </p>

      <div v-else-if="history.length" class="list">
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
      </div>

      <div v-else class="empty">
        <div class="empty-icon">🍿</div>
        <p>还没有观看记录</p>
        <button class="btn btn-ghost" @click="router.push('/')">去挑一部</button>
      </div>
    </template>

    <p class="footer">易宸短剧 · V1 内测</p>
  </main>
</template>

<style scoped>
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

.section-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin: 26px 2px 12px;
}

.section-head h2 {
  font-size: 16px;
  font-weight: 700;
}

.count {
  font-size: 11px;
  color: var(--muted);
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

.footer {
  margin-top: 34px;
  text-align: center;
  font-size: 10px;
  color: #44444c;
  letter-spacing: 0.6px;
}
</style>