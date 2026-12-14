<script setup lang="ts">
/**
 * 后台内联图标。
 *
 * 不引 @element-plus/icons-vue：后台只需要十来个线性图标，内联一份 24×24
 * 的 stroke 图形既不用加依赖，也不用担心包体里塞进一百多个用不到的图标。
 */
withDefaults(defineProps<{ name: string; size?: number }>(), { size: 16 })
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="1.7"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    class="app-icon"
  >
    <g v-if="name === 'film'">
      <rect x="2.5" y="4.5" width="19" height="15" rx="2.5" />
      <path d="M7.5 4.5v15M16.5 4.5v15M2.5 9.5h5M2.5 14.5h5M16.5 9.5h5M16.5 14.5h5" />
    </g>
    <g v-else-if="name === 'layers'">
      <path d="M12 3.5 3.5 8l8.5 4.5L20.5 8 12 3.5Z" />
      <path d="M3.5 12.5 12 17l8.5-4.5" />
      <path d="M3.5 16.5 12 21l8.5-4.5" />
    </g>
    <g v-else-if="name === 'orders'">
      <path d="M6 3.5h9l3 3v13a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1Z" />
      <path d="M14.5 3.5V7H18M8.5 11h7M8.5 14.5h7M8.5 18h4" />
    </g>
    <g v-else-if="name === 'chart'">
      <path d="M4 4v16h16" />
      <path d="M7.5 15.5l3.5-4 3 2.5 4-6" />
    </g>
    <g v-else-if="name === 'users'">
      <circle cx="9" cy="8.5" r="3.2" />
      <path d="M3 19.5c.6-3 2.8-4.6 6-4.6s5.4 1.6 6 4.6" />
      <path d="M16 5.6a3 3 0 0 1 0 5.8M18 15.2c2 .6 3.2 2 3.5 4.3" />
    </g>
    <g v-else-if="name === 'play'">
      <circle cx="12" cy="12" r="8.5" />
      <path d="M10.5 9l5 3-5 3V9Z" />
    </g>
    <g v-else-if="name === 'list'">
      <path d="M8 6.5h12M8 12h12M8 17.5h12" />
      <circle cx="4.2" cy="6.5" r="0.9" fill="currentColor" stroke="none" />
      <circle cx="4.2" cy="12" r="0.9" fill="currentColor" stroke="none" />
      <circle cx="4.2" cy="17.5" r="0.9" fill="currentColor" stroke="none" />
    </g>
    <g v-else-if="name === 'shield'">
      <path d="M12 3l7 3v5.5c0 4.2-2.8 7.6-7 9.5-4.2-1.9-7-5.3-7-9.5V6l7-3Z" />
      <path d="M9.3 12l1.9 1.9 3.6-3.8" />
    </g>
    <g v-else-if="name === 'refresh'">
      <path d="M20 12a8 8 0 1 1-2.4-5.7" />
      <path d="M20 4v4h-4" />
    </g>
    <g v-else-if="name === 'logout'">
      <path d="M14 5.5H6.5a1 1 0 0 0-1 1v11a1 1 0 0 0 1 1H14" />
      <path d="M17 8.5l3.5 3.5L17 15.5M20.5 12h-10" />
    </g>
    <g v-else-if="name === 'wallet'">
      <rect x="3" y="6" width="18" height="13" rx="2.5" />
      <path d="M3 10h18" />
      <circle cx="16.5" cy="14.5" r="1.1" fill="currentColor" stroke="none" />
    </g>
    <g v-else-if="name === 'unlock'">
      <rect x="4.5" y="10.5" width="15" height="9.5" rx="2" />
      <path d="M8 10.5V7.5a4 4 0 0 1 7.5-1.9" />
    </g>
    <g v-else-if="name === 'user-plus'">
      <circle cx="10" cy="8.5" r="3.2" />
      <path d="M4 19.5c.6-3 2.8-4.6 6-4.6s5.4 1.6 6 4.6" />
      <path d="M18 8v6M15 11h6" />
    </g>
    <g v-else-if="name === 'gauge'">
      <path d="M4.5 17a8 8 0 1 1 15 0" />
      <path d="M12 13.5l3.6-3.6" />
      <circle cx="12" cy="13.5" r="1.1" fill="currentColor" stroke="none" />
    </g>
    <g v-else-if="name === 'plus'">
      <path d="M12 5v14M5 12h14" />
    </g>
    <g v-else-if="name === 'dots'">
      <circle cx="12" cy="5.5" r="1.4" fill="currentColor" stroke="none" />
      <circle cx="12" cy="12" r="1.4" fill="currentColor" stroke="none" />
      <circle cx="12" cy="18.5" r="1.4" fill="currentColor" stroke="none" />
    </g>
    <g v-else-if="name === 'search'">
      <circle cx="11" cy="11" r="6.5" />
      <path d="M16 16l4 4" />
    </g>
    <g v-else-if="name === 'chevron'">
      <path d="M6 9l6 6 6-6" />
    </g>
    <g v-else-if="name === 'panel'">
      <rect x="3" y="4.5" width="18" height="15" rx="2.5" />
      <path d="M9.5 4.5v15" />
    </g>
  </svg>
</template>

<style scoped>
.app-icon {
  display: block;
  flex: none;
}
</style>