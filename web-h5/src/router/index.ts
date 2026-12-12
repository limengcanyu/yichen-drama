import { createRouter, createWebHistory } from 'vue-router'
import HomeView from '../pages/HomeView.vue'
import DramaView from '../pages/DramaView.vue'
import PlayView from '../pages/PlayView.vue'
import LoginView from '../pages/LoginView.vue'
import MeView from '../pages/MeView.vue'
import WalletView from '../pages/WalletView.vue'
import SearchView from '../pages/SearchView.vue'
import RankingView from '../pages/RankingView.vue'
import TheaterView from '../pages/TheaterView.vue'
import LegalView from '../pages/LegalView.vue'
import AboutView from '../pages/AboutView.vue'

export const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/', name: 'home', component: HomeView },
    { path: '/drama/:dramaId', name: 'drama', component: DramaView, props: true },
    { path: '/play/:dramaId/:episodeNo', name: 'play', component: PlayView, props: true },
    { path: '/search', name: 'search', component: SearchView },
    { path: '/theater', name: 'theater', component: TheaterView },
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
