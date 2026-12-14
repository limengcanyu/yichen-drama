<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from './stores/auth'
import LegalGate from './components/LegalGate.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

// 详情与播放是全屏沉浸式，不显示底栏
const showTabBar = computed(
  () => route.path === '/' || route.path === '/theater' || route.path === '/rankings' || route.path === '/me'
)

function go(path: string) {
  if (route.path === path) return
  void router.push(path)
}

function goLogin() {
  void router.push({ path: '/login', query: { redirect: route.fullPath } })
}
</script>

<template>
  <div class="app">
    <div class="screen" :class="{ 'with-tab': showTabBar }">
      <router-view />
    </div>

    <nav v-if="showTabBar" class="tabbar">
      <button class="tab" :class="{ on: route.path === '/' }" @click="go('/')">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path
            d="M3 10.4 12 3l9 7.4V20a1 1 0 0 1-1 1h-5.5v-6h-5v6H4a1 1 0 0 1-1-1z"
            fill="currentColor"
          />
        </svg>
        <span>首页</span>
      </button>

      <button class="tab" :class="{ on: route.path === '/theater' }" @click="go('/theater')">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <rect x="3.2" y="4.5" width="17.6" height="15" rx="2.6" fill="none" stroke="currentColor" stroke-width="1.8" />
          <path d="M3.2 9.4h17.6M9.4 9.4v10.1" fill="none" stroke="currentColor" stroke-width="1.6" />
        </svg>
        <span>剧场</span>
      </button>

      <button class="tab" :class="{ on: route.path === '/rankings' }" @click="go('/rankings')">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M6 20V11M12 20V4M18 20v-6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
        </svg>
        <span>榜单</span>
      </button>

      <button class="tab" :class="{ on: route.path === '/me' }" @click="auth.loggedIn ? go('/me') : goLogin()">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="8.5" r="4" fill="none" stroke="currentColor" stroke-width="1.8" />
          <path d="M4.5 20c1.4-3.8 4-5.6 7.5-5.6s6.1 1.8 7.5 5.6" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" />
        </svg>
        <span>我的</span>
      </button>
    </nav>

    <LegalGate />
  </div>
</template>

<style scoped>
.app {
  min-height: 100vh;
  background: var(--bg);
  display: flex;
  justify-content: center;
}

.screen {
  width: 100%;
  max-width: 480px;
  min-height: 100vh;
  background: var(--bg-grad);
  position: relative;
  /* 用 clip 而不是 hidden：hidden 会把 .screen 变成滚动容器，
     里面的 position: sticky 头部就永远不吸顶了 */
  overflow-x: clip;
}

/* 细噪点：挂在手机壳上而不是 body，宽屏时不会铺到壳外；
   fixed 让它只绘制视口，长页面滚动时纹理不跟着内容拉伸 */
.screen::after {
  content: "";
  position: fixed;
  inset: 0;
  margin: 0 auto;
  max-width: 480px;
  z-index: 3;
  pointer-events: none;
  opacity: 0.07;
  background-image: var(--noise);
  background-size: 140px 140px;
}

.screen.with-tab {
  padding-bottom: calc(64px + var(--safe-bottom));
}

@media (min-width: 520px) {
  .app {
    background: #000;
  }

  .screen {
    box-shadow: 0 0 0 1px var(--line);
  }
}

.tabbar {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  z-index: 40;
  display: flex;
  justify-content: center;
  gap: 4px;
  padding-bottom: var(--safe-bottom);
  background: rgba(10, 10, 12, 0.86);
  backdrop-filter: blur(18px);
  border-top: 1px solid var(--line);
}

.tab {
  /* 固定 96px 在 320px 宽的小屏上放不下四个（4×96+gap > 320），会被裁掉两侧；
     改成自适应宽度、宽屏封顶 96px */
  flex: 1 1 0;
  min-width: 0;
  max-width: 96px;
  height: 56px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 3px;
  color: var(--muted);
  font-size: 11px;
  letter-spacing: 0.4px;
  transition: color 0.18s ease;
}

.tab svg {
  width: 23px;
  height: 23px;
}

.tab.on {
  color: #fff;
}
</style>