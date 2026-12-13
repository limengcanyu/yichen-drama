import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '../layouts/AdminLayout.vue'
import { TOKEN_KEY, USER_KEY } from '../api/http'
import { canManageAccounts } from '../utils/adminRules'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('../pages/LoginView.vue'),
      meta: { public: true },
    },
    {
      path: '/',
      component: AdminLayout,
      redirect: '/dramas',
      children: [
        { path: 'dramas', name: 'dramas', component: () => import('../pages/DramaListView.vue') },
        { path: 'dramas/:id', name: 'drama-edit', component: () => import('../pages/DramaEditView.vue') },
        {
          path: 'dramas/:id/insight',
          name: 'drama-insight',
          component: () => import('../pages/DramaInsightView.vue'),
        },
        { path: 'orders', name: 'orders', component: () => import('../pages/OrdersView.vue') },
        { path: 'dashboard', name: 'dashboard', component: () => import('../pages/DashboardView.vue') },
        {
          path: 'users/segments',
          name: 'user-segments',
          component: () => import('../pages/UserSegmentView.vue'),
        },
        { path: 'play-logs', name: 'play-logs', component: () => import('../pages/PlayLogsView.vue') },
        {
          path: 'audit-logs',
          name: 'audit-logs',
          component: () => import('../pages/AuditLogsView.vue'),
          meta: { superOnly: true },
        },
        {
          path: 'admins',
          name: 'admins',
          component: () => import('../pages/AdminUsersView.vue'),
          meta: { superOnly: true },
        },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/dramas' },
  ],
})

router.beforeEach((to) => {
  const loggedIn = Boolean(localStorage.getItem(TOKEN_KEY))
  if (to.meta.public) {
    return loggedIn && to.path === '/login' ? '/dramas' : true
  }
  if (!loggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  // 账号管理只对超管开放；直接敲 URL 也挡回，别指望菜单隐藏
  if (to.meta.superOnly) {
    let role = ''
    try {
      role = JSON.parse(localStorage.getItem(USER_KEY) || '{}').role || ''
    } catch {
      role = ''
    }
    if (!canManageAccounts(role)) return { path: '/dramas' }
  }
  return true
})

export default router