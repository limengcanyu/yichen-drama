<script setup lang="ts">
/**
 * 统计卡（KpiCard）。
 *
 * 后台四个页面手抄了 18 份同样的结构，这里收成组件。样式仍走全局 `.stat`
 * 系列类，组件只负责模板——观感与 P13-02 定下来的完全一致，样式守卫也不用改。
 */
import AppIcon from './AppIcon.vue'

withDefaults(
  defineProps<{
    icon: string
    label: string
    value: string | number
    /** 数值后缀，渲染成 <small>集</small> 那种小字 */
    unit?: string
    /** 标签下方那行灰字说明 */
    sub?: string
    tone?: '' | 'success' | 'warning'
    iconSize?: number
  }>(),
  { unit: '', sub: '', tone: '', iconSize: 17 },
)
</script>

<template>
  <div class="card stat">
    <span class="stat-icon" :class="tone ? `tone-${tone}` : ''">
      <AppIcon :name="icon" :size="iconSize" />
    </span>
    <div class="stat-body">
      <span class="stat-label">{{ label }}</span>
      <strong class="stat-value">{{ value }}<small v-if="unit">{{ unit }}</small></strong>
      <span v-if="sub" class="stat-sub">{{ sub }}</span>
    </div>
  </div>
</template>