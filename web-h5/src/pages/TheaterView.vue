<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { getTheater } from '../api/content'
import { useTheater } from '../composables/useTheater'
import PosterCover from '../components/PosterCover.vue'
import CollectionRail from '../components/CollectionRail.vue'

const router = useRouter()

const theater = useTheater({
  fetch: (perCategory) => getTheater(perCategory)
})

function openDrama(id: number) {
  void router.push(`/drama/${id}`)
}

/** 「查看全部」复用首页列表：首页支持 ?categoryId= 预选分类 */
function openCategory(id: number) {
  void router.push({ path: '/', query: { categoryId: String(id) } })
}

onMounted(() => {
  void theater.load()
})

onBeforeUnmount(() => theater.dispose())
</script>

<template>
  <main class="theater">
    <header class="top">
      <div class="head">
        <h1 class="title">剧场</h1>
        <p class="hint">按题材逛 · 一屏看全</p>
      </div>
    </header>

    <CollectionRail page="theater" />

    <p v-if="theater.error.value" class="state">
      {{ theater.error.value }}
      <button class="retry" @click="theater.load()">重试</button>
    </p>

    <section v-if="theater.loading.value && !theater.sections.value.length" class="section">
      <div class="skeleton title-ph"></div>
      <div class="rail">
        <div v-for="i in 3" :key="i" class="skeleton card-ph"></div>
      </div>
    </section>

    <template v-else>
      <section v-for="s in theater.sections.value" :key="s.category.id" class="section">
        <div class="section-head">
          <h2 class="section-title">{{ s.category.name }}</h2>
          <button v-if="s.total > s.dramas.length" class="more" @click="openCategory(s.category.id)">
            查看全部 {{ s.total }} 部
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M9 6l6 6-6 6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
            </svg>
          </button>
        </div>

        <div class="rail" :class="{ sparse: s.dramas.length <= 2 }">
          <article
            v-for="d in s.dramas"
            :key="d.id"
            class="card"
            @click="openDrama(d.id)"
          >
            <div class="cover">
              <PosterCover :drama-id="d.id" :title="d.title" :cover-url="d.coverUrl" ratio="3:4" />
              <span class="badge">{{ d.totalEpisodes }} 集全</span>
            </div>
            <h3 class="name">{{ d.title }}</h3>
          </article>
        </div>
      </section>
    </template>

    <div v-if="theater.loaded.value && !theater.sections.value.length && !theater.error.value" class="empty">
      <div class="empty-icon">🎬</div>
      <p>还没有上线的剧</p>
    </div>
  </main>
</template>

<style scoped>
.theater {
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
  color: var(--text);
}

.hint {
  font-size: 11px;
  color: var(--muted);
}

.section {
  margin-bottom: 20px;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}

.section-title {
  font-size: 16px;
  font-weight: 700;
  /* 和入口带一样显式给色：页面标题不要靠继承 */
  color: var(--text);
}

.more {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 12px;
  color: var(--muted);
}

.more svg {
  width: 13px;
  height: 13px;
}

.rail {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 4px;
  scroll-snap-type: x mandatory;
  -webkit-overflow-scrolling: touch;
  /* 两端渐隐落在 padding 上，避免吃掉首尾卡片与剧名 */
  padding-left: 14px;
  padding-right: 14px;
  margin-left: -14px;
  margin-right: -14px;
  mask-image: var(--edge-fade);
  -webkit-mask-image: var(--edge-fade);
}

.rail::-webkit-scrollbar {
  display: none;
}

/* 固定 108 宽是为了横滑时露出半张卡；一组只有一两部时这么宽会留下大片空白，
 * 稀疏组改成均分一行（上限对齐首页两列），多剧的组仍按 108 横滑。 */
.rail.sparse .card {
  flex: 1 1 0;
  /* 40 = 页面左右 padding 28 + 卡间距 12；只有一张时也和对齐成两列时的宽，不会撑成一整行 */
  max-width: calc((100vw - 40px) / 2);
}

.card {
  flex: 0 0 108px;
  scroll-snap-align: start;
  transition: transform var(--dur-fast) var(--ease-out);
}

.card:active {
  transform: scale(0.97);
}

.cover {
  position: relative;
}

.badge {
  position: absolute;
  top: 6px;
  left: 6px;
  padding: 2px 7px;
  border-radius: var(--radius-pill);
  font-size: 10px;
  font-weight: 600;
  color: #fff;
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.name {
  margin-top: 6px;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.3;
  color: var(--text);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  /* 两行标题按字均分，避免「重生之我在都市当大 / 佬」这种单字孤行 */
  text-wrap: balance;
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

.title-ph {
  width: 84px;
  height: 16px;
  margin-bottom: 12px;
  border-radius: 4px;
}

.card-ph {
  flex: 0 0 108px;
  height: 144px;
  border-radius: var(--radius-m);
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