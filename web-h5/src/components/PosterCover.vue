<script setup lang="ts">
import { computed, ref } from 'vue'
import { posterSources } from '../utils/poster'

const props = defineProps<{
  dramaId: number
  title: string
  coverUrl?: string
  ratio?: '9:16' | '3:4' | '16:9'
  /** card：卡片里的封面（轻遮罩）；hero：详情页整幅大图（重遮罩，页面别再叠一层） */
  shade?: 'card' | 'hero'
}>()

const broken = ref(false)
// 演示数据没有 cover_key 时用本地兜底图（有 WebP 版本）；真实运营封面走 coverUrl
const sources = computed(() => posterSources(props.dramaId, props.coverUrl))
const src = computed(() => sources.value.src)
const webpSrc = computed(() => sources.value.webpSrc)
const showImage = computed(() => !broken.value)
</script>

<template>
  <div class="poster" :data-ratio="ratio ?? '3:4'" :data-shade="shade ?? 'card'">
    <picture v-if="showImage">
      <source v-if="webpSrc" :srcset="webpSrc" type="image/webp" />
      <img :src="src" :alt="title" loading="lazy" @error="broken = true" />
    </picture>
    <div v-else class="fallback">
      <span>{{ title.slice(0, 1) }}</span>
    </div>
    <!-- 统一遮罩：顶部压一点给角标，底部压一段给热度 / 标题（P14-02）；
         hero 变体压得更重，详情页的标题和底栏要压在图上读得清（P14-03） -->
    <div class="veil" aria-hidden="true"></div>
  </div>
</template>

<style scoped>
.poster {
  position: relative;
  width: 100%;
  overflow: hidden;
  background: linear-gradient(160deg, #1d1d23, #0c0c0f);
  border-radius: var(--radius-m);
  box-shadow: inset 0 0 0 1px var(--hairline);
}

.veil {
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: linear-gradient(
    180deg,
    rgba(0, 0, 0, 0.28) 0%,
    rgba(0, 0, 0, 0) 22%,
    rgba(0, 0, 0, 0) 62%,
    rgba(0, 0, 0, 0.5) 100%
  );
}

.poster[data-shade="hero"] .veil {
  /* 详情页的标题压在整幅图下缘，那一段必须接近 --bg，否则白字读不清 */
  background: linear-gradient(
    180deg,
    rgba(8, 8, 10, 0.5) 0%,
    rgba(8, 8, 10, 0.1) 24%,
    rgba(8, 8, 10, 0.55) 62%,
    rgba(8, 8, 10, 0.96) 88%,
    #08080a 100%
  );
}

.poster[data-ratio="9:16"] {
  aspect-ratio: 9 / 16;
}

.poster[data-ratio="3:4"] {
  aspect-ratio: 3 / 4;
}

.poster[data-ratio="16:9"] {
  aspect-ratio: 16 / 9;
}

picture {
  display: block;
  width: 100%;
  height: 100%;
}

img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transform: scale(1.01);
}

.fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 44px;
  font-weight: 700;
  color: rgba(255, 255, 255, 0.22);
  background:
    radial-gradient(circle at 30% 20%, rgba(255, 45, 85, 0.35), transparent 55%),
    radial-gradient(circle at 75% 80%, rgba(80, 120, 255, 0.28), transparent 55%),
    #131318;
}
</style>