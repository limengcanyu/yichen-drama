import { readFileSync } from 'node:fs'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 版本号只认根目录的 VERSION 一个来源（后台、H5、后端共用），
// 「我的」页与「关于」页显示的就是这个值。
const version = readFileSync(new URL('../VERSION', import.meta.url), 'utf8').trim()

export default defineConfig({
  plugins: [vue()],
  define: { __APP_VERSION__: JSON.stringify(version) },
  build: {
    // hls.js 是播放页动态 import 出来的独立包（600KB 上下），首屏不下它，
    // 默认 500KB 的提示每次构建都刷一条噪音，这里按实际调高
    chunkSizeWarningLimit: 700,
    rollupOptions: {
      output: {
        // 框架三件套单独成块：改业务代码不会把它推进哈希，用户能命中缓存
        manualChunks: {
          vendor: ['vue', 'vue-router', 'pinia']
        }
      }
    }
  },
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