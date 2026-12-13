<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import AppIcon from '../components/AppIcon.vue'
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

const appVersion = __APP_VERSION__

const pageTitle = computed(() => {
  const title = route.meta.title
  return typeof title === 'string' ? title : '运营后台'
})

const displayName = computed(() => auth.user?.displayName || auth.user?.username || '管理员')
const initial = computed(() => displayName.value.slice(0, 1))
const roleLabel = computed(() => (auth.user?.role === 'SUPER_ADMIN' ? '超级管理员' : '运营'))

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
    <el-aside width="216px" class="aside">
      <div class="brand">
        <span class="brand-mark">易</span>
        <span class="brand-text">
          <span class="brand-name">易宸短剧</span>
          <span class="brand-sub">运营后台</span>
        </span>
      </div>

      <el-scrollbar class="nav">
        <el-menu :default-active="active" router class="menu">
          <el-menu-item-group title="内容">
            <el-menu-item index="/dramas">
              <AppIcon name="film" :size="17" />
              <span>剧集管理</span>
            </el-menu-item>
          </el-menu-item-group>

          <el-menu-item-group title="交易">
            <el-menu-item index="/orders">
              <AppIcon name="orders" :size="17" />
              <span>订单与流水</span>
            </el-menu-item>
          </el-menu-item-group>

          <el-menu-item-group title="数据">
            <el-menu-item index="/dashboard">
              <AppIcon name="chart" :size="17" />
              <span>数据看板</span>
            </el-menu-item>
            <el-menu-item index="/users/segments">
              <AppIcon name="users" :size="17" />
              <span>用户分群</span>
            </el-menu-item>
            <el-menu-item index="/play-logs">
              <AppIcon name="play" :size="17" />
              <span>播放明细</span>
            </el-menu-item>
          </el-menu-item-group>

          <el-menu-item-group v-if="canManageAccounts(auth.user?.role)" title="系统">
            <el-menu-item index="/audit-logs">
              <AppIcon name="list" :size="17" />
              <span>操作日志</span>
            </el-menu-item>
            <el-menu-item index="/admins">
              <AppIcon name="shield" :size="17" />
              <span>账号管理</span>
            </el-menu-item>
          </el-menu-item-group>
        </el-menu>
      </el-scrollbar>

      <div class="aside-foot">
        <span class="env"><span class="env-dot" />本地环境</span>
        <span class="build">v{{ appVersion }}</span>
      </div>
    </el-aside>

    <el-container>
      <el-header height="56px" class="header">
        <div class="crumb">
          <span class="crumb-root">运营后台</span>
          <span class="crumb-sep">/</span>
          <strong class="crumb-now">{{ pageTitle }}</strong>
        </div>
        <div class="account">
          <span class="avatar">{{ initial }}</span>
          <span class="who">
            <span class="name">{{ displayName }}</span>
            <span class="role">{{ roleLabel }}</span>
          </span>
          <span class="divider" />
          <el-tooltip content="退出登录" placement="bottom">
            <button class="icon-btn" type="button" aria-label="退出登录" @click="logout">
              <AppIcon name="logout" :size="17" />
            </button>
          </el-tooltip>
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
  background: transparent;
}

.aside {
  display: flex;
  flex-direction: column;
  /* 侧栏用近实深色：深色玻璃透出浅色背景只会发灰，且与 el-main 同级 blur 会触发绘制问题 */
  background: rgba(14, 20, 32, 0.94);
  border-right: 1px solid rgba(255, 255, 255, 0.06);
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 56px;
  padding: 0 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.06);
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

.nav {
  flex: 1;
  min-height: 0;
}

.menu {
  --el-menu-bg-color: transparent;
  --el-menu-text-color: var(--yc-side-ink);
  --el-menu-active-color: #fff;
  --el-menu-hover-bg-color: rgba(255, 255, 255, 0.06);
  border-right: none;
  padding: 6px 0 10px;
}

.menu :deep(.el-menu-item-group__title) {
  padding: 14px 20px 6px;
  font-size: 11px;
  line-height: 1;
  letter-spacing: 0.08em;
  color: #5d6778;
}

.menu :deep(.el-menu-item) {
  position: relative;
  height: 40px;
  line-height: 40px;
  margin: 2px 10px;
  padding-left: 12px !important;
  gap: 10px;
  border-radius: var(--yc-radius-sm);
  font-size: 13px;
}

.menu :deep(.el-menu-item .app-icon) {
  color: var(--yc-side-ink-3);
  transition: color 0.15s;
}

.menu :deep(.el-menu-item:hover .app-icon) {
  color: var(--yc-side-ink);
}

.menu :deep(.el-menu-item.is-active) {
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.13), rgba(255, 255, 255, 0.05));
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.12);
  font-weight: 600;
}

.menu :deep(.el-menu-item.is-active .app-icon) {
  color: #fff;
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

.aside-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
  font-size: 11px;
  color: var(--yc-side-ink-3);
}

.env {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.env-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #37b26c;
  box-shadow: 0 0 0 3px rgba(55, 178, 108, 0.16);
}

.build {
  font-variant-numeric: tabular-nums;
  letter-spacing: 0.02em;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: rgba(255, 255, 255, 0.94);
  border-bottom: 1px solid rgba(15, 23, 42, 0.06);
  padding: 0 24px;
}

.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  color: var(--yc-ink-3);
}

.crumb-sep {
  color: var(--yc-border-strong);
}

.crumb-now {
  font-size: 14px;
  font-weight: 600;
  color: var(--yc-ink);
}

.account {
  display: flex;
  align-items: center;
  gap: 10px;
}

.avatar {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: linear-gradient(135deg, #5b78ff, var(--yc-primary));
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  flex: none;
}

.who {
  display: flex;
  flex-direction: column;
  gap: 1px;
  line-height: 1.25;
}

.name {
  font-size: 13px;
  font-weight: 500;
  color: var(--yc-ink);
}

.role {
  font-size: 11px;
  color: var(--yc-ink-3);
}

.divider {
  width: 1px;
  height: 18px;
  margin: 0 2px;
  background: var(--yc-border);
}

.icon-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border: none;
  border-radius: var(--yc-radius-sm);
  background: transparent;
  color: var(--yc-ink-3);
  cursor: pointer;
  transition:
    background 0.15s,
    color 0.15s;
}

.icon-btn:hover {
  background: var(--yc-surface-2);
  color: var(--yc-ink);
}

.main {
  padding: 0;
}
</style>