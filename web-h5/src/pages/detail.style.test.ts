/**
 * P14-03 详情页与选集守卫
 *
 * 守三件事：遮罩只在封面组件里定义、热度全站只有一份写法、详情页的角与横排
 * 接的是同一套 token。像素不测。
 */
import { describe, expect, it } from 'vitest'

import detail from './DramaView.vue?raw'
import home from './HomeView.vue?raw'
import ranking from './RankingView.vue?raw'
import search from './SearchView.vue?raw'
import poster from '../components/PosterCover.vue?raw'
import theme from '../styles/theme.css?raw'

describe('详情页与选集', () => {
  it('hero 遮罩收进 PosterCover，页面不再自己盖一层', () => {
    expect(detail).toContain('shade="hero"')
    expect(detail).not.toContain('hero-shade')
    expect(poster).toContain("shade?: 'card' | 'hero'")
    expect(poster).toMatch(/data-shade="hero"/)
  })

  it('热度只有 HeatTag 一份，四个页面都引用它', () => {
    for (const src of [detail, home, ranking, search]) {
      expect(src).toContain('<HeatTag')
      // 页面里不该再有内联火苗 path
      expect(src).not.toContain('M12 2s4.5 4.2 4.5 8.2')
    }
    expect(detail).toContain('<HeatTag :value="drama.heat"')
  })

  it('猜你喜欢角标与首页同源（胶囊 + 玻璃底）', () => {
    expect(detail).toMatch(/\.rel-badge\s*\{[^}]*var\(--radius-pill\)/)
    expect(detail).toMatch(/\.rel-badge\s*\{[^}]*var\(--surface-glass\)/)
    expect(detail).toMatch(/\.rel-badge\s*\{[^}]*top:\s*6px/)
  })

  it('猜你喜欢横排两端渐隐，且留白承接', () => {
    expect(detail).toMatch(/\.rel-row\s*\{[^}]*mask-image:\s*var\(--edge-fade\)/)
    expect(detail).toMatch(/\.rel-row\s*\{[^}]*padding-left:\s*12px/)
    expect(detail).toMatch(/\.rel-row\s*\{[^}]*margin-left:\s*-12px/)
  })

  it('卡片按压只走 .tap，选集格子不再 transition: all', () => {
    expect(detail).toContain('class="rel-card tap"')
    expect(detail).not.toContain('.rel-card:active')
    expect(detail).not.toMatch(/transition:\s*all/)
    expect(detail).toMatch(/transition:\s*\n?\s*background var\(--dur-fast\)/)
  })

  it('底栏压暗走 --foot-bg，与 --bg 同源', () => {
    expect(theme).toMatch(/--foot-bg:\s*linear-gradient/)
    expect(detail).toMatch(/\.cta\s*\{[^}]*background:\s*var\(--foot-bg\)/)
    expect(detail).not.toContain('rgba(8, 8, 10, 0.92)')
  })

  it('没有简介就不渲染，不写全站共用的假文案', () => {
    expect(detail).toContain('v-if="drama.description"')
    expect(detail).not.toContain('落魄千金与冷面总裁的一纸婚约')
  })
})