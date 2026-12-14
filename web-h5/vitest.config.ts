import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

/** 单测覆盖纯逻辑（组合式函数、store）与设计令牌契约；不测具体像素与真实播放。 */
export default defineConfig({
  plugins: [vue()],
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.ts'],
    restoreMocks: true,
    // 样式守卫要读 theme.css 的原文：默认 vitest 把 CSS 全桩成空串，连 ?raw
    // 一起吞掉。只放开这一支，组件测试里的样式行为保持不变。
    css: { include: [/theme\.css/] }
  }
})