<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useAdminAuthStore } from '../stores/adminAuth'
import { canManageAccounts } from '../utils/adminRules'

const route = useRoute()
const router = useRouter()
const auth = useAdminAuthStore()

const active = computed(() => {
  if (route.path.startsWith('/dramas')) return '/dramas'
  if (route.path.startsWith('/admins')) return '/admins'
  if (route.path.startsWith('/audit-logs')) return '/audit-logs'
  return route.path
})

// 令牌可能是「上一个库时代」留下的：进后台先回查身份，失效就干净地回登录页
onMounted(() => {
  auth.restore().catch(() => {
    auth.logout()
    if (route.path !== '/login') router.replace('/login')
  })
})

async function logout() {
  await ElMessageBox.confirm('确定退出登录？', '提示', { type: 'warning' })
  auth.logout()
  router.replace('/login')
}
</script>

<template>
  <el-container class="layout">
    <el-aside width="200px" class="aside">
      <div class="brand">易宸短剧 · 运营后台</div>
      <el-menu :default-active="active" router class="menu">
        <el-menu-item index="/dramas">剧集管理</el-menu-item>
        <el-menu-item index="/orders">订单与流水</el-menu-item>
        <el-menu-item index="/dashboard">数据看板</el-menu-item>
        <el-menu-item index="/users/segments">用户分群</el-menu-item>
        <el-menu-item index="/play-logs">播放明细</el-menu-item>
        <el-menu-item v-if="canManageAccounts(auth.user?.role)" index="/audit-logs">操作日志</el-menu-item>
        <el-menu-item v-if="canManageAccounts(auth.user?.role)" index="/admins">账号管理</el-menu-item>
      </el-menu>
    </el-aside>
    <el-container>
      <el-header height="56px" class="header">
        <span />
        <div class="account">
          <span class="name">{{ auth.user?.displayName || auth.user?.username || '管理员' }}</span>
          <el-tag size="small" type="info">{{ auth.user?.role === 'SUPER_ADMIN' ? '超管' : '运营' }}</el-tag>
          <el-button link type="primary" @click="logout">退出</el-button>
        </div>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout {
  min-height: 100vh;
  background: #f5f6f8;
}

.aside {
  background: #fff;
  border-right: 1px solid #ebeef5;
}

.brand {
  padding: 18px 20px;
  font-weight: 600;
  font-size: 15px;
  color: #1f2329;
  border-bottom: 1px solid #f0f1f3;
}

.menu {
  border-right: none;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
}

.account {
  display: flex;
  align-items: center;
  gap: 10px;
}

.name {
  font-size: 14px;
  color: #1f2329;
}

.main {
  padding: 20px;
}
</style>