<script setup lang="ts">
const menus = ['剧集管理', '分集与转码', '订单与流水', '数据看板']
</script>

<template>
  <el-container class="layout">
    <el-aside width="200px">
      <div class="brand">易宸短剧</div>
      <el-menu default-active="0">
        <el-menu-item v-for="(item, index) in menus" :key="item" :index="String(index)">
          {{ item }}
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-main>
      <h2>P0 骨架</h2>
      <p>后台工程已就绪，业务页面在 P5 落地。</p>
    </el-main>
  </el-container>
</template>

<style scoped>
.layout {
  min-height: 100vh;
}

.brand {
  padding: 18px 20px;
  font-weight: 600;
  font-size: 16px;
  border-bottom: 1px solid #eee;
}
</style>