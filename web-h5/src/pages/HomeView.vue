<script setup lang="ts">
import { onMounted, ref } from 'vue'

const version = ref('连接中…')
const status = ref('')

onMounted(async () => {
  try {
    const res = await fetch('/api/v1/system/info')
    const body = await res.json()
    version.value = body?.data?.version ?? '未知'
    status.value = `后端可用，traceId ${body?.traceId ?? '-'}`
  } catch {
    status.value = '后端未启动（先跑 deploy 里的 compose 与 server）'
  }
})
</script>

<template>
  <main class="boot">
    <h1>易宸短剧</h1>
    <p>P0 骨架 · server 版本 {{ version }}</p>
    <p class="hint">{{ status }}</p>
    <p class="hint">播放联调：<a href="/play/9301/1">/play/9301/1</a></p>
  </main>
</template>

<style scoped>
.boot {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: center;
  background: #0f0f12;
  color: #f5f5f7;
  font-family: -apple-system, "PingFang SC", sans-serif;
}

h1 {
  font-size: 28px;
  letter-spacing: 2px;
}

.hint {
  color: #8a8a92;
  font-size: 13px;
}

a {
  color: #6ea8fe;
}
</style>