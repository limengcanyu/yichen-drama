import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

/** 单测只覆盖纯逻辑（组合式函数、store），不测样式与真实播放。 */
export default defineConfig({
  plugins: [vue()],
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.ts'],
    restoreMocks: true
  }
})