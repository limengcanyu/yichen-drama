<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => (route.name === 'orders' ? '订单与流水' : '数据看板'))
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>{{ title }}</h2>
        <p class="muted">这一块还没开始做，先留个入口。</p>
      </div>
    </div>
    <div class="panel">
      <el-empty description="后续版本开放" />
    </div>
  </div>
</template>

<style scoped>
.panel {
  padding: 24px;
}
</style>