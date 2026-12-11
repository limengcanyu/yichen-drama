<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => (route.name === 'orders' ? '订单与流水' : '数据看板'))
</script>

<template>
  <div class="page">
    <h2>{{ title }}</h2>
    <el-empty description="后续版本开放" />
  </div>
</template>

<style scoped>
.page {
  background: #fff;
  border-radius: 8px;
  padding: 24px;
}

h2 {
  margin: 0 0 16px;
  font-size: 16px;
  color: #1f2329;
}
</style>