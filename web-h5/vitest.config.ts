import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

/** 单测覆盖纯逻辑（组合式函数、store）与设计令牌契约；不测具体像素与真实播放。 */
export default defineConfig({
  plugins: [vue()],
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.ts'],
    restoreMocks: true
  }
})