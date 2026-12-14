<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getRankings } from '../api/content'
import { useRanking } from '../composables/useRanking'
import { heatLabel } from '../utils/heat'
import PosterCover from '../components/PosterCover.vue'

const router = useRouter()

const ranking = useRanking({
  fetch: (type, limit) => getRankings(type, limit)
})

/** 副标题跟着 tab 走：「按热度实时排序」放在新剧榜上就是错的 */
const hint = computed(() =>
  ranking.type.value === 'new' ? '按上线时间排序 · 新剧优先' : '按热度实时排序 · 每日更新'
)

const tabs = [
  { key: 'hot' as const, label: '热播榜' },
  { key: 'new' as const, label: '新剧榜' }
]

/** 前三名单独加重：第 1 名金色，2/3 名减淡，其余走灰 */
function rankClass(rank: number) {
  if (rank === 1) return 'rank gold'
  if (rank <= 3) return 'rank silver'
  return 'rank'
}

function openDrama(id: number) {
  void router.push(`/drama/${id}`)
}

onMounted(() => {
  void ranking.load('hot')
})

onBeforeUnmount(() => ranking.dispose())
</script>

<template>
  <main class="ranking">
    <header class="top">
      <div class="head">
        <h1 class="title">{{ ranking.title.value || '榜单' }}</h1>
        <p class="hint">{{ hint }}</p>
      </div>
    </header>

    <div class="seg">
      <button
        v-for="t in tabs"
        :key="t.key"
        class="seg-btn"
        :class="{ on: ranking.type.value === t.key }"
        @click="ranking.pick(t.key)"
      >
        {{ t.label }}
      </button>
    </div>

    <p v-if="ranking.error.value" class="state">
      {{ ranking.error.value }}
      <button class="retry" @click="ranking.retry()">重试</button>
    </p>

    <section v-if="ranking.loading.value && !ranking.items.value.length" class="list">
      <div v-for="i in 5" :key="i" class="row">
        <div class="skeleton rank-ph"></div>
        <div class="skeleton cover-ph"></div>
        <div class="meta">
          <div class="skeleton line" style="width: 62%"></div>
          <div class="skeleton line" style="width: 38%"></div>
        </div>
      </div>
    </section>

    <section v-else class="list">
      <article
        v-for="item in ranking.items.value"
        :key="item.drama.id"
        class="row"
        @click="openDrama(item.drama.id)"
      >
        <span :class="rankClass(item.rank)">{{ item.rank }}</span>
        <div class="cover">
          <PosterCover
            :drama-id="item.drama.id"
            :title="item.drama.title"
            :cover-url="item.drama.coverUrl"
            ratio="3:4"
          />
        </div>
        <div class="meta">
          <h2 class="name">{{ item.drama.title }}</h2>
          <p class="sub">{{ item.drama.subtitle || '易宸短剧出品' }}</p>
          <p class="tags">
            <span>{{ item.drama.totalEpisodes }} 集全</span>
            <span class="heat">
              <svg viewBox="0 0 24 24" aria-hidden="true">
                <path
                  d="M12 2s4.5 4.2 4.5 8.2c0 1.4-.6 2.4-1.5 3 .3-2-.6-3.6-1.8-4.8.2 2.4-1 4-2.4 5.2-1 .9-1.8 2-1.8 3.4 0 2 1.6 3.6 3.9 3.6 3 0 5.1-2.3 5.1-5.4C18 8.7 12 2 12 2z"
                />
              </svg>
              {{ heatLabel(item.drama.heat) }}
            </span>
          </p>
        </div>
        <button class="play" aria-label="播放" @click.stop="openDrama(item.drama.id)">
          <svg viewBox="0 0 24 24" aria-hidden="true">
            <path d="M8 5.5v13l11-6.5z" fill="currentColor" />
          </svg>
        </button>
      </article>
    </section>

    <div v-if="ranking.loaded.value && !ranking.items.value.length && !ranking.error.value" class="empty">
      <div class="empty-icon">🏆</div>
      <p>榜单还空着，等第一批剧上线</p>
    </div>
  </main>
</template>

<style scoped>
.ranking {
  padding: 0 14px 28px;
}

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

.seg {
  display: flex;
  gap: 8px;
  margin: 4px 0 14px;
  padding: 4px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 999px;
}

.seg-btn {
  flex: 1;
  height: 32px;
  border-radius: 999px;
  font-size: 13px;
  color: var(--text-2);
  transition: background 0.2s, color 0.2s;
}

.seg-btn.on {
  background: var(--accent-soft);
  color: #fff;
  font-weight: 600;
}

.list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px 8px 4px;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: var(--radius-m);
  transition: background var(--dur-fast) var(--ease-out);
}

.row:active {
  background: var(--surface-2);
}

.rank {
  width: 26px;
  flex: 0 0 26px;
  text-align: center;
  font-size: 17px;
  font-weight: 800;
  font-style: italic;
  color: var(--muted);
}

.rank.gold {
  color: var(--gold);
  font-size: 20px;
  text-shadow: 0 0 14px rgba(255, 192, 70, 0.45);
}

.rank.silver {
  color: #e6e6ea;
  font-size: 19px;
}

.cover {
  width: 58px;
  flex: 0 0 58px;
}

.meta {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.name {
  font-size: 14px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sub {
  font-size: 11px;
  color: var(--muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.tags {
  display: flex;
  gap: 10px;
  font-size: 11px;
  color: var(--text-2);
}

.heat {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--gold);
}

.heat svg {
  width: 11px;
  height: 11px;
  fill: var(--gold);
  filter: drop-shadow(0 0 5px rgba(255, 192, 70, 0.4));
}

.play {
  width: 30px;
  height: 30px;
  flex: 0 0 30px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: var(--accent-soft);
  color: var(--accent);
}

.play svg {
  width: 16px;
  height: 16px;
}

.state {
  margin: 18px 0;
  font-size: 13px;
  color: var(--muted);
}

.retry {
  margin-left: 8px;
  color: var(--accent);
  font-size: 13px;
}

.empty {
  margin-top: 60px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
}

.empty-icon {
  font-size: 34px;
  margin-bottom: 10px;
}

.rank-ph {
  background: var(--surface-2);
  border-radius: 6px;
  font-size: 0;
}

.cover-ph {
  height: 77px;
  border-radius: var(--radius-s);
}

.line {
  height: 9px;
  border-radius: 4px;
  background: var(--surface-2);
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
</style>