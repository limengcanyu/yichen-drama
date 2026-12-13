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
      <div class="brand">
        <span class="brand-mark">易</span>
        <span class="brand-text">
          <span class="brand-name">易宸短剧</span>
          <span class="brand-sub">运营后台</span>
        </span>
      </div>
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
  background: var(--yc-bg);
}

.aside {
  background: var(--yc-side);
  border-right: 1px solid transparent;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 18px 16px;
}

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  flex: none;
  border-radius: 8px;
  background: linear-gradient(135deg, #5b78ff, var(--yc-primary));
  color: #fff;
  font-size: 13px;
  font-weight: 600;
}

.brand-text {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.brand-name {
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.2px;
  color: #fff;
}

.brand-sub {
  font-size: 11px;
  color: var(--yc-side-ink-3);
}

.menu {
  --el-menu-bg-color: var(--yc-side);
  --el-menu-text-color: var(--yc-side-ink);
  --el-menu-active-color: #fff;
  --el-menu-hover-bg-color: var(--yc-side-active);
  border-right: none;
  padding: 6px 0;
}

.menu :deep(.el-menu-item) {
  position: relative;
  height: 42px;
  line-height: 42px;
  margin: 2px 10px;
  border-radius: var(--yc-radius-sm);
  font-size: 13px;
}

.menu :deep(.el-menu-item.is-active) {
  background: var(--yc-side-active);
  font-weight: 600;
}

.menu :deep(.el-menu-item.is-active)::before {
  content: '';
  position: absolute;
  left: 0;
  top: 10px;
  bottom: 10px;
  width: 2px;
  border-radius: 2px;
  background: var(--yc-primary);
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: var(--yc-surface);
  border-bottom: 1px solid var(--yc-border);
}

.account {
  display: flex;
  align-items: center;
  gap: 10px;
}

.name {
  font-size: 13px;
  font-weight: 500;
  color: var(--yc-ink);
}

.main {
  padding: 0;
}
</style>