<template>
  <div class="app">
    <router-view />
  </div>
</template>

<style>
html,
body {
  margin: 0;
  background: #0f0f12;
  color: #f5f5f7;
  font-family: -apple-system, BlinkMacSystemFont, "PingFang SC", "Helvetica Neue", sans-serif;
  -webkit-font-smoothing: antialiased;
}

button {
  font-family: inherit;
  cursor: pointer;
}

/* 手机竖屏优先，桌面居中限宽，App 内是 WebView */
.app {
  max-width: 480px;
  margin: 0 auto;
  min-height: 100vh;
  background: #0f0f12;
}
</style>
