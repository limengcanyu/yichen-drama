<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { listCollections } from '../api/content'
import { createCollectionShowWatcher, type ShowWatcher } from '../utils/collectionExposure'
import PosterCover from './PosterCover.vue'
import type { CollectionBrief } from '../api/types'

const props = withDefaults(defineProps<{ page?: string }>(), { page: 'home' })

const router = useRouter()

/** 空数组就不渲染整块：入口是附赠内容，没有专题时首页不该多一条空标题（D-71） */
const collections = ref<CollectionBrief[]>([])

/** 卡片 50% 可见 + 停留 1 秒才算曝光（P16-04，D-103） */
const rail = ref<HTMLElement>()
let watcher: ShowWatcher | undefined

function watchExposure() {
  watcher?.disconnect()
  watcher = createCollectionShowWatcher(props.page)
  const cards = rail.value?.querySelectorAll<HTMLElement>('[data-collection-id]') ?? []
  cards.forEach((el) => watcher?.observe(el, Number(el.dataset.collectionId)))
}

function open(id: number) {
  void router.push(`/collection/${id}`)
}

async function load() {
  try {
    collections.value = await listCollections()
  } catch {
    // 附属卡片失败就整块不出现，不在首页正文里报错（同续看卡的做法）
    collections.value = []
  }
}

onMounted(async () => {
  await load()
  watchExposure()
})

onBeforeUnmount(() => {
  watcher?.disconnect()
})
</script>

<template>
  <section v-if="collections.length" class="band">
    <div class="band-head">
      <h2 class="band-title">专题</h2>
      <span class="band-hint">运营精选</span>
    </div>

    <div ref="rail" class="rail">
      <button
        v-for="c in collections"
        :key="c.id"
        class="ccard tap"
        :data-collection-id="c.id"
        @click="open(c.id)"
      >
        <span class="thumb">
          <PosterCover :drama-id="c.coverDramaId" :title="c.name" :cover-url="c.coverUrl" ratio="3:4" />
        </span>
        <span class="body">
          <span class="name">{{ c.name }}</span>
          <span v-if="c.summary" class="summary">{{ c.summary }}</span>
          <span class="meta">
            <span class="count">{{ c.dramaCount }} 部</span>
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M9 6l6 6-6 6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
            </svg>
          </span>
        </span>
      </button>
    </div>
  </section>
</template>

<style scoped>
.band {
  margin-bottom: 14px;
  /* 正文默认色没落在 body 上，这块整体显式给一次，子元素继承 */
  color: var(--text);
}

.band-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 8px;
}

.band-title {
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.5px;
  /* 别靠继承：h2 一旦落在没有 color 的容器里会退回浏览器默认黑 */
  color: var(--text);
}

.band-hint {
  font-size: 11px;
  color: var(--muted);
}

.rail {
  display: flex;
  gap: 10px;
  overflow-x: auto;
  padding-bottom: 2px;
  scroll-snap-type: x mandatory;
  -webkit-overflow-scrolling: touch;
  /* 渐隐落在留白上，首尾卡片不被裁（同剧场 rail） */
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

/* 200×96：竖版海报卡会把 375 首屏的剧集网格挤下去（D-73） */
.ccard {
  flex: 0 0 200px;
  width: 200px;
  max-width: 200px;
  overflow: hidden;
  display: flex;
  align-items: center;
  gap: 10px;
  height: 96px;
  padding: 8px;
  scroll-snap-align: start;
  border-radius: var(--radius-m);
  border: 1px solid var(--line);
  background: var(--surface);
  text-align: left;
  transition: transform var(--dur-fast) var(--ease-out);
}

.ccard:active {
  transform: scale(0.97);
}

.thumb {
  flex: 0 0 60px;
  width: 60px;
  height: 80px;
  border-radius: 8px;
  overflow: hidden;
  background: var(--surface-2);
  box-shadow: inset 0 0 0 1px var(--hairline);
}


.body {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 3px;
}

.name {
  font-size: 14px;
  font-weight: 600;
  line-height: 1.3;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.summary {
  font-size: 11px;
  line-height: 1.3;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.meta {
  display: flex;
  align-items: center;
  gap: 2px;
  margin-top: 2px;
}

.count {
  font-size: 11px;
  color: var(--accent);
}

.meta svg {
  width: 12px;
  height: 12px;
  color: var(--muted);
}
</style>