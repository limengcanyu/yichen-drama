import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    // 跑 npm run build 会重写 dist，dev 的 watcher 会把它当成变更，
    // 整页白屏重载一次——排除掉，改完配置记得重启 dev
    watch: {
      ignored: ['**/dist/**', '**/node_modules/**', '**/.git/**']
    },
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true
      }
    }
  }
})