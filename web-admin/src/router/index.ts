import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '../layouts/AdminLayout.vue'
import { TOKEN_KEY, USER_KEY } from '../api/http'
import { can } from '../utils/adminRules'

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
        { path: 'dramas', name: 'dramas', component: () => import('../pages/DramaListView.vue'), meta: { title: '剧集管理' } },
        { path: 'dramas/:id', name: 'drama-edit', component: () => import('../pages/DramaEditView.vue'), meta: { title: '剧集编辑' } },
        {
          path: 'dramas/:id/insight',
          name: 'drama-insight',
          component: () => import('../pages/DramaInsightView.vue'),
          meta: { title: '剧集数据' },
        },
        {
          path: 'collections',
          name: 'collections',
          component: () => import('../pages/CollectionListView.vue'),
          meta: { title: '专题管理' },
        },
        {
          path: 'collections/:id(\\d+)/insight',
          name: 'collection-insight',
          component: () => import('../pages/CollectionInsightView.vue'),
          meta: { title: '专题数据' },
        },
        {
          path: 'collections/:id(\\d+)',
          name: 'collection-edit',
          component: () => import('../pages/CollectionEditView.vue'),
          meta: { title: '专题编辑' },
        },
        { path: 'orders', name: 'orders', component: () => import('../pages/OrdersView.vue'), meta: { title: '订单与流水' } },
        { path: 'dashboard', name: 'dashboard', component: () => import('../pages/DashboardView.vue'), meta: { title: '数据看板' } },
        {
          path: 'users/segments',
          name: 'user-segments',
          component: () => import('../pages/UserSegmentView.vue'),
          meta: { title: '用户分群' },
        },
        { path: 'play-logs', name: 'play-logs', component: () => import('../pages/PlayLogsView.vue'), meta: { title: '播放明细' } },
        {
          path: 'audit-logs',
          name: 'audit-logs',
          component: () => import('../pages/AuditLogsView.vue'),
          meta: { capability: 'AUDIT_VIEW', title: '操作日志' },
        },
        {
          path: 'admins',
          name: 'admins',
          component: () => import('../pages/AdminUsersView.vue'),
          meta: { capability: 'ACCOUNT_MANAGE', title: '账号管理' },
        },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/dramas' },
  ],
})

// 标签页标题跟着页面走，开着多个后台标签时能分清
router.afterEach((to) => {
  const title = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = title ? `${title} · 易宸短剧后台` : '易宸短剧管理后台'
})

router.beforeEach((to) => {
  const loggedIn = Boolean(localStorage.getItem(TOKEN_KEY))
  if (to.meta.public) {
    return loggedIn && to.path === '/login' ? '/dramas' : true
  }
  if (!loggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  // 页面级权限也读能力位：直接敲 URL 一样挡回，别指望菜单隐藏
  if (to.meta.capability) {
    let capabilities: string[] = []
    try {
      capabilities = JSON.parse(localStorage.getItem(USER_KEY) || '{}').capabilities || []
    } catch {
      capabilities = []
    }
    if (!can(capabilities, to.meta.capability as never)) return { path: '/dramas' }
  }
  return true
})

export default router