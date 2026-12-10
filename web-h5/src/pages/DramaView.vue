<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getDrama } from '../api/content'
import { ApiError } from '../api/http'
import type { DramaDetail, Episode } from '../api/types'
import { useAuthStore } from '../stores/auth'

const props = defineProps<{ dramaId: string }>()
const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const drama = ref<DramaDetail | null>(null)
const loading = ref(true)
const error = ref('')
const notice = ref('')

const dramaId = computed(() => Number(props.dramaId))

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
    // 付费集先登录，登录后回到本页继续
    void router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  if (!episode.free) {
    notice.value = `第 ${episode.no} 集需 ${episode.coinPrice} 金币解锁，金币功能在 P4 上线`
    return
  }
  void router.push(`/play/${dramaId.value}/${episode.no}`)
}

function back() {
  void router.push('/')
}

onMounted(load)
</script>

<template>
  <main class="detail">
    <button class="back" @click="back">← 返回</button>

    <p v-if="loading" class="hint">加载中…</p>
    <p v-else-if="error" class="hint">
      {{ error }}
      <button class="link" @click="load">重试</button>
    </p>

    <template v-else-if="drama">
      <section class="head">
        <div class="cover">
          <img v-if="drama.coverUrl" :src="drama.coverUrl" :alt="drama.title" />
          <span v-else class="initial">{{ drama.title.slice(0, 1) }}</span>
        </div>
        <div class="info">
          <h1>{{ drama.title }}</h1>
          <p class="sub">{{ drama.subtitle }}</p>
          <p class="meta">{{ drama.totalEpisodes }} 集 · 🔥 {{ drama.heat }}</p>
        </div>
      </section>

      <p v-if="drama.description" class="desc">{{ drama.description }}</p>

      <h2 class="section">选集</h2>
      <div class="eps">
        <button
          v-for="e in drama.episodes"
          :key="e.id"
          class="ep"
          :class="{ locked: e.locked, free: e.free }"
          @click="play(e)"
        >
          <span class="no">{{ e.no }}</span>
          <span v-if="e.locked" class="tag">🔒 {{ e.coinPrice }}</span>
          <span v-else class="tag">免费</span>
        </button>
      </div>

      <p v-if="notice" class="notice">{{ notice }}</p>
      <p v-if="!drama.episodes.length" class="hint">还没有可播的集</p>
    </template>
  </main>
</template>

<style scoped>
.detail {
  min-height: 100vh;
  padding: 20px 16px 40px;
  box-sizing: border-box;
}

.back {
  border: none;
  background: none;
  color: #8a8a92;
  font-size: 14px;
  padding: 0 0 16px;
}

.head {
  display: flex;
  gap: 14px;
}

.cover {
  flex: none;
  width: 108px;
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
  font-size: 30px;
  color: #4a4a55;
}

.info h1 {
  margin: 2px 0 6px;
  font-size: 19px;
}

.sub {
  margin: 0 0 8px;
  color: #cfcfd6;
  font-size: 13px;
}

.meta {
  margin: 0;
  color: #6f6f78;
  font-size: 12px;
}

.desc {
  margin: 16px 0 0;
  color: #8a8a92;
  font-size: 13px;
  line-height: 1.6;
}

.section {
  margin: 24px 0 12px;
  font-size: 15px;
}

.eps {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 10px;
}

.ep {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 10px 0;
  border-radius: 10px;
  border: 1px solid #2e2e34;
  background: #17171b;
  color: #f5f5f7;
}

.ep.free {
  border-color: rgba(255, 95, 109, 0.5);
}

.ep .no {
  font-size: 15px;
  font-weight: 600;
}

.ep .tag {
  font-size: 10px;
  color: #8a8a92;
}

.ep.locked .tag {
  color: #ffb454;
}

.notice {
  margin-top: 18px;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(255, 180, 84, 0.12);
  color: #ffb454;
  font-size: 13px;
}

.hint {
  color: #8a8a92;
  font-size: 13px;
  padding: 16px 0;
}

.link {
  border: none;
  background: none;
  color: #6ea8fe;
  font-size: 13px;
  padding: 0;
}
</style>