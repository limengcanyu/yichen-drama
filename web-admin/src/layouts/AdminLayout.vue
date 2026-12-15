<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import AppIcon from '../components/AppIcon.vue'
import { useAdminAuthStore } from '../stores/adminAuth'
import { can } from '../utils/adminRules'

type NavItem = { path: string; icon: string; label: string }
type NavGroup = { key: string; title: string; items: NavItem[]; adminOnly?: boolean }

const route = useRoute()
const router = useRouter()
const auth = useAdminAuthStore()

const NAV_COLLAPSE_KEY = 'yc.admin.navCollapsed'
const NAV_CLOSED_KEY = 'yc.admin.navClosedGroups'

/** 侧栏分组：顺序即展示顺序，adminOnly 的组只对具备 ACCOUNT_MANAGE 的身份出现 */
const navGroups: NavGroup[] = [
  {
    key: 'content',
    title: '内容',
    items: [
      { path: '/dramas', icon: 'film', label: '剧集管理' },
      { path: '/collections', icon: 'layers', label: '专题管理' },
    ],
  },
  { key: 'trade', title: '交易', items: [{ path: '/orders', icon: 'orders', label: '订单与流水' }] },
  {
    key: 'data',
    title: '数据',
    items: [
      { path: '/dashboard', icon: 'chart', label: '数据看板' },
      { path: '/users/segments', icon: 'users', label: '用户分群' },
      { path: '/play-logs', icon: 'play', label: '播放明细' },
    ],
  },
  {
    key: 'system',
    title: '系统',
    adminOnly: true,
    items: [
      { path: '/audit-logs', icon: 'list', label: '操作日志' },
      { path: '/admins', icon: 'shield', label: '账号管理' },
    ],
  },
]

function readFlag(key: string): boolean {
  try {
    return localStorage.getItem(key) === '1'
  } catch {
    return false
  }
}

function readClosed(): Record<string, boolean> {
  try {
    const raw = JSON.parse(localStorage.getItem(NAV_CLOSED_KEY) || '{}')
    return raw && typeof raw === 'object' ? raw : {}
  } catch {
    return {}
  }
}

// 折叠态与分组收起状态都留在本地：后台是天天开的工具，刷新不该重置布局
const collapsed = ref(readFlag(NAV_COLLAPSE_KEY))
const closedGroups = ref<Record<string, boolean>>(readClosed())

watch(collapsed, (value) => localStorage.setItem(NAV_COLLAPSE_KEY, value ? '1' : '0'))
watch(
  closedGroups,
  (value) => localStorage.setItem(NAV_CLOSED_KEY, JSON.stringify(value)),
  { deep: true },
)

function toggleGroup(key: string) {
  closedGroups.value = { ...closedGroups.value, [key]: !closedGroups.value[key] }
}

function groupHasActive(group: NavGroup) {
  return group.items.some((item) => active.value.startsWith(item.path))
}

/** 手动收起 + 不含当前页才算真收起；当前页所在组始终展开 */
function isGroupClosed(group: NavGroup) {
  return Boolean(closedGroups.value[group.key]) && !groupHasActive(group)
}

const groups = computed(() =>
  navGroups.filter((group) => !group.adminOnly || can(auth.user?.capabilities, 'ACCOUNT_MANAGE')),
)
/**
 * 折叠后分组标题消失，四组图标连成一条竖列，看久了分不清哪几个是一组。
 * 给每组第一项打标，样式侧在它上面画一条分隔线。
 */
const flatItems = computed(() =>
  groups.value.flatMap((group) =>
    group.items.map((item, i) => ({ ...item, groupStart: i === 0 })),
  ),
)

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
    <el-aside :width="collapsed ? '64px' : '216px'" class="aside" :class="{ collapsed }">
      <div class="brand">
        <span class="brand-mark">易</span>
        <span v-if="!collapsed" class="brand-text">
          <span class="brand-name">易宸短剧</span>
          <span class="brand-sub">运营后台</span>
        </span>
      </div>

      <el-scrollbar class="nav">
        <el-menu
          :default-active="active"
          router
          :collapse="collapsed"
          :collapse-transition="false"
          class="menu"
        >
          <template v-if="collapsed">
            <el-menu-item
              v-for="item in flatItems"
              :key="item.path"
              :index="item.path"
              :class="{ 'is-group-start': item.groupStart }"
            >
              <AppIcon :name="item.icon" :size="18" />
              <template #title>{{ item.label }}</template>
            </el-menu-item>
          </template>

          <template v-else>
            <el-menu-item-group v-for="group in groups" :key="group.key">
              <template #title>
                <button
                  class="group-head"
                  type="button"
                  :aria-expanded="!isGroupClosed(group)"
                  @click="toggleGroup(group.key)"
                >
                  <span>{{ group.title }}</span>
                  <AppIcon
                    class="group-chev"
                    :class="{ closed: isGroupClosed(group) }"
                    name="chevron"
                    :size="14"
                  />
                </button>
              </template>
              <el-menu-item
                v-for="item in group.items"
                v-show="!isGroupClosed(group)"
                :key="item.path"
                :index="item.path"
              >
                <AppIcon :name="item.icon" :size="17" />
                <template #title>{{ item.label }}</template>
              </el-menu-item>
            </el-menu-item-group>
          </template>
        </el-menu>
      </el-scrollbar>

      <div v-if="!collapsed" class="aside-foot">
        <span class="env"><span class="env-dot" />本地环境</span>
        <span class="build">v{{ appVersion }}</span>
      </div>
    </el-aside>

    <el-container class="body">
      <el-header height="56px" class="header">
        <div class="header-left">
          <el-tooltip :content="collapsed ? '展开菜单' : '收起菜单'" placement="bottom">
            <button
              class="icon-btn fold-btn"
              type="button"
              :aria-label="collapsed ? '展开菜单' : '收起菜单'"
              @click="collapsed = !collapsed"
            >
              <AppIcon name="panel" :size="17" />
            </button>
          </el-tooltip>
          <div class="crumb">
            <span class="crumb-root">运营后台</span>
            <span class="crumb-sep">/</span>
            <strong class="crumb-now">{{ pageTitle }}</strong>
          </div>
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
  /* 壳层锁一屏：顶栏与侧栏不跟内容滚，滚动只发生在 .page 里 */
  height: 100vh;
  overflow: hidden;
  background: transparent;
}

.body {
  min-height: 0;
  overflow: hidden;
}

.aside {
  display: flex;
  flex-direction: column;
  /* 侧栏用近实深色：深色玻璃透出浅色背景只会发灰，且与 el-main 同级 blur 会触发绘制问题 */
  background: rgba(14, 20, 32, 0.94);
  border-right: 1px solid rgba(255, 255, 255, 0.06);
  /* 不做 width 过渡：内置浏览器（软件渲染）下 transition 会停在起始值，宽度直接跳变更稳 */
  overflow: hidden;
}

.aside.collapsed .brand {
  justify-content: center;
  padding: 0;
}

.aside.collapsed .menu :deep(.el-menu-item) {
  margin: 4px 8px;
  padding: 0 !important;
  justify-content: center;
}

/* 折叠态图标外面还包着一层 tooltip 触发层，它自带 20px 左右 padding，
   48px 的条目里图标就比中线右偏 4.5px。48 − 图标 18 = 30，左右各 15 正好居中。 */
.aside.collapsed .menu :deep(.el-menu-tooltip__trigger) {
  padding: 0 15px !important;
}

/* 折叠态没有分组标题，靠一条细线把「内容 / 交易 / 数据 / 系统」分开，
   第一个分组顶上不用画（紧贴品牌栏） */
.aside.collapsed .menu :deep(.el-menu-item.is-group-start) {
  position: relative;
  margin-top: 13px;
}

.aside.collapsed .menu :deep(.el-menu-item.is-group-start:first-child) {
  margin-top: 4px;
}

.aside.collapsed .menu :deep(.el-menu-item.is-group-start:not(:first-child))::before {
  content: '';
  position: absolute;
  top: -7px;
  left: 14px;
  right: 14px;
  height: 1px;
  background: rgba(255, 255, 255, 0.09);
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
  padding: 14px 18px 6px;
  font-size: 11px;
  line-height: 1;
  /* 中文加 0.08em 字距会散架，收 0.02em 只留一点呼吸 */
  letter-spacing: 0.02em;
  font-weight: 600;
  color: #8a95a8;
}

.group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 2px 0;
  border: none;
  background: none;
  color: inherit;
  font: inherit;
  letter-spacing: inherit;
  text-align: left;
  cursor: pointer;
  transition: color 0.15s;
}

.group-head:hover {
  color: #9aa6bb;
}

.group-chev {
  color: #7b8698;
  transition: transform 0.18s;
}

.group-chev.closed {
  transform: rotate(-90deg);
}

.menu :deep(.el-menu-item) {
  position: relative;
  height: 40px;
  line-height: 40px;
  margin: 2px 10px;
  /* 16 + 图标 17 + 间距 10 = 53，与品牌名（16+28+10=54）基本对齐 */
  padding-left: 16px !important;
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

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.fold-btn {
  margin-left: -6px;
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
  display: flex;
  flex-direction: column;
  min-height: 0;
  padding: 0;
  overflow: hidden;
}
</style>