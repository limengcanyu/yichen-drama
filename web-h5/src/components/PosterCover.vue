<script setup lang="ts">
import { computed, ref } from 'vue'
import { posterSources } from '../utils/poster'

const props = defineProps<{ dramaId: number; title: string; coverUrl?: string; ratio?: '9:16' | '3:4' | '16:9' }>()

const broken = ref(false)
// 演示数据没有 cover_key 时用本地兜底图（有 WebP 版本）；真实运营封面走 coverUrl
const sources = computed(() => posterSources(props.dramaId, props.coverUrl))
const src = computed(() => sources.value.src)
const webpSrc = computed(() => sources.value.webpSrc)
const showImage = computed(() => !broken.value)
</script>

<template>
  <div class="poster" :data-ratio="ratio ?? '3:4'">
    <picture v-if="showImage">
      <source v-if="webpSrc" :srcset="webpSrc" type="image/webp" />
      <img :src="src" :alt="title" loading="lazy" @error="broken = true" />
    </picture>
    <div v-else class="fallback">
      <span>{{ title.slice(0, 1) }}</span>
    </div>
  </div>
</template>

<style scoped>
.poster {
  position: relative;
  width: 100%;
  overflow: hidden;
  background: linear-gradient(160deg, #1d1d23, #0c0c0f);
  border-radius: var(--radius-m);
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