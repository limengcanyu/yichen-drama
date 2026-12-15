import { readFileSync } from 'node:fs'
import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

// 版本号只认根目录的 VERSION 一个来源：后台、H5、后端读的都是它，
// 免得后台写着 v1.6.0、H5 还停在 v0.1.0 这种各说各话。
const version = readFileSync(new URL('../VERSION', import.meta.url), 'utf8').trim()

export default defineConfig({
  plugins: [vue()],
  define: { __APP_VERSION__: JSON.stringify(version) },
  build: {
    // Element Plus 单独成块的 949KB 是预期内的：全量引入，不做按需。
    // 真要压到 500 以下得换成 unplugin-vue-components 按需引入，
    // 那是单独一轮的活（见 docs/14 的「已知限制」），不是靠调阈值解决的。
    chunkSizeWarningLimit: 1000,
    rollupOptions: {
      output: {
        // 组件库单独成块：它一个月变不了一次，业务代码天天改，
        // 混在一个 index 里等于每次发版都让运营重新下一遍 Element Plus。
        manualChunks: {
          vendor: ['vue', 'vue-router', 'pinia'],
          'element-plus': ['element-plus', '@element-plus/icons-vue']
        }
      }
    }
  },
  server: {
    port: 5174,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true
      }
    }
  },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.ts']
  }
})