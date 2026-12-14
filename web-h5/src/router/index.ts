import { createRouter, createWebHistory } from 'vue-router'
// 首页是首屏，直接进主包；其余页面按路由拆包，第一次进某个页面才拉它那一份代码
import HomeView from '../pages/HomeView.vue'

const DramaView = () => import('../pages/DramaView.vue')
const PlayView = () => import('../pages/PlayView.vue')
const LoginView = () => import('../pages/LoginView.vue')
const MeView = () => import('../pages/MeView.vue')
const WalletView = () => import('../pages/WalletView.vue')
const SearchView = () => import('../pages/SearchView.vue')
const RankingView = () => import('../pages/RankingView.vue')
const TheaterView = () => import('../pages/TheaterView.vue')
const CollectionView = () => import('../pages/CollectionView.vue')
const LegalView = () => import('../pages/LegalView.vue')
const AboutView = () => import('../pages/AboutView.vue')

export const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/', name: 'home', component: HomeView },
    { path: '/drama/:dramaId', name: 'drama', component: DramaView, props: true },
    { path: '/play/:dramaId/:episodeNo', name: 'play', component: PlayView, props: true },
    { path: '/search', name: 'search', component: SearchView },
    { path: '/theater', name: 'theater', component: TheaterView },
    { path: '/collection/:id', name: 'collection', component: CollectionView, props: true },
    { path: '/rankings', name: 'rankings', component: RankingView },
    { path: '/login', name: 'login', component: LoginView },
    { path: '/me', name: 'me', component: MeView },
    { path: '/wallet', name: 'wallet', component: WalletView },
    { path: '/policy/privacy', name: 'privacy', component: LegalView, props: { doc: 'privacy' } },
    { path: '/policy/terms', name: 'terms', component: LegalView, props: { doc: 'terms' } },
    { path: '/about', name: 'about', component: AboutView },
    { path: '/:pathMatch(.*)*', redirect: '/' }
  ]
})