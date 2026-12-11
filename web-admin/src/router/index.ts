import { createRouter, createWebHistory } from 'vue-router'
import AdminLayout from '../layouts/AdminLayout.vue'
import { TOKEN_KEY } from '../api/http'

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
        { path: 'orders', name: 'orders', component: () => import('../pages/PlaceholderView.vue') },
        { path: 'dashboard', name: 'dashboard', component: () => import('../pages/PlaceholderView.vue') },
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
  return loggedIn ? true : { path: '/login', query: { redirect: to.fullPath } }
})

export default router