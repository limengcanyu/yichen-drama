/**
 * 热度标签：SVG 火苗 + 金色数字，全站同一份写法（P14-03）。
 * 之前首页、榜单、搜索、详情各抄了一版 markup，改火苗形状要改四处。
 */
<script setup lang="ts">
import { computed } from 'vue'
import { heatLabel } from '../utils/heat'

const props = withDefaults(
  defineProps<{
    value: number
    /** sm：卡片角上的小字（11px）；md：详情页 chip 里的一档（12px） */
    size?: 'sm' | 'md'
    /** 前面是否带上「热度」两个字，详情页的 chip 需要 */
    label?: boolean
  }>(),
  { size: 'sm', label: false }
)

const text = computed(() => heatLabel(props.value))
</script>

<template>
  <span class="heat" :data-size="size">
    <svg viewBox="0 0 24 24" aria-hidden="true">
      <path
        d="M12 2s4.5 4.2 4.5 8.2c0 1.4-.6 2.4-1.5 3 .3-2-.6-3.6-1.8-4.8.2 2.4-1 4-2.4 5.2-1 .9-1.8 2-1.8 3.4 0 2 1.6 3.6 3.9 3.6 3 0 5.1-2.3 5.1-5.4C18 8.7 12 2 12 2z"
      />
    </svg>
    <span v-if="label" class="cap">热度</span>
    <span class="num">{{ text }}</span>
  </span>
</template>

<style scoped>
.heat {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--gold);
  line-height: 1;
  white-space: nowrap;
}

.heat svg {
  width: 11px;
  height: 11px;
  fill: var(--gold);
  filter: drop-shadow(0 0 5px rgba(255, 192, 70, 0.4));
}

.num {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.cap {
  opacity: 0.72;
}

.heat[data-size="sm"] {
  font-size: 11px;
}

.heat[data-size="md"] {
  font-size: 12px;
}

.heat[data-size="md"] svg {
  width: 12px;
  height: 12px;
}
</style>