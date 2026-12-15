import { readFileSync } from 'node:fs'
import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'
import AutoImport from 'unplugin-auto-import/vite'
import Components from 'unplugin-vue-components/vite'
import { ElementPlusResolver } from 'unplugin-vue-components/resolvers'

// 版本号只认根目录的 VERSION 一个来源：后台、H5、后端读的都是它，
// 免得后台写着 v1.6.0、H5 还停在 v0.1.0 这种各说各话。
const version = readFileSync(new URL('../VERSION', import.meta.url), 'utf8').trim()

export default defineConfig({
  plugins: [
    vue(),
    // Element Plus 按需引入：模板里写 <el-table> 就只打进 table 那一个组件，
    // 不再让整包进首屏（首屏 js gzip 373KB → 145KB）。
    // dts 关掉是有意的：生成的 components.d.ts 会把 el-table-column 插槽的 row
    // 标成 DefaultRow（Record<PropertyKey, any>），页面里遍地把 row 交给自己的
    // 类型化函数就会报“缺属性”，28 处噪音换不来收益 —— 后台页面的行为由 203 条
    // 组件测试兜底，模板拼错会直接挂测试，比 tsc 更早发现。
    AutoImport({ resolvers: [ElementPlusResolver()], dts: false }),
    Components({ resolvers: [ElementPlusResolver()], dts: false }),
  ],
  define: { __APP_VERSION__: JSON.stringify(version) },
  build: {
    // 按需之后最大的块是 element-plus 里被十几处共用的 core（约 240KB），
    // 阈值保持 500 默认即可，真冒出来就说明有人整包 import 了。
    rollupOptions: {
      output: {
        // 框架三件套单独成块：业务代码天天改，不该让它们跟着重新下载。
        manualChunks: {
          vendor: ['vue', 'vue-router', 'pinia'],
        },
      },
    },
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
    include: ['src/**/*.test.ts'],
    // 按需引入会让每个组件自己 import 一份 theme-chalk 的 css。
    // vitest 默认把 node_modules 走 external，遇到 .css 就报 Unknown file extension，
    // 所以 element-plus 必须 inline 进来走 vite 的转换管道。
    server: { deps: { inline: ['element-plus'] } }
  }
})