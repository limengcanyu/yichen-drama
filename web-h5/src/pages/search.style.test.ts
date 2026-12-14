/**
 * P14-05-04 搜索页守卫
 *
 * 搜索页是 P14 的最后一页。守的是它与前四页的「同一套」：
 * 吸顶头、返回钮、输入框焦点态、角标、空态、骨架屏、按压。
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const read = (p: string) => readFileSync(resolve(here, p), 'utf8')

const search = read('./SearchView.vue')
const home = read('./HomeView.vue')
const theme = read('../styles/theme.css')

describe('搜索页', () => {
  it('吸顶头与首页四页同款', () => {
    expect(search).toMatch(/\.bar\s*\{[^}]*background:\s*var\(--head-bg\)/)
    expect(search).toMatch(/\.bar\s*\{[^}]*backdrop-filter:\s*blur\(10px\)/)
    // 纯色底压不住 --bg-grad，滚动时是一条色差带
    expect(search).not.toContain('var(--bg) 78%')
  })

  it('返回钮与详情页、钱包页、登录页同款', () => {
    expect(search).toMatch(/\.back\s*\{[^}]*width:\s*34px/)
    expect(search).toMatch(/\.back\s*\{[^}]*border-radius:\s*50%/)
    expect(search).toMatch(/\.back\s*\{[^}]*background:\s*var\(--surface-glass\)/)
    expect(search).toMatch(/\.back\s*\{[^}]*backdrop-filter:\s*blur\(10px\)/)
    expect(search).toContain('class="back tap"')
  })

  it('搜索框焦点态与登录页输入框一致', () => {
    expect(search).toMatch(/\.field:focus-within\s*\{[^}]*border-color:\s*var\(--accent\)/)
    expect(search).toMatch(/\.field:focus-within\s*\{[^}]*box-shadow:\s*0 0 0 3px var\(--accent-soft\)/)
  })

  it('角标与首页是同一套', () => {
    // 两页的 .badge 都该是胶囊 + 玻璃底 + 10px
    for (const src of [search, home]) {
      expect(src).toMatch(/\.badge\s*\{[^}]*border-radius:\s*var\(--radius-pill\)/)
      expect(src).toMatch(/\.badge\s*\{[^}]*background:\s*var\(--surface-glass\)/)
      expect(src).toMatch(/\.badge\s*\{[^}]*font-size:\s*10px/)
    }
    expect(search).not.toContain('rgba(0, 0, 0, 0.55)')
    // 文案统一，两种说法不该并存
    expect(search).toContain('{{ d.totalEpisodes }} 集全')
  })

  it('空态不再拿 emoji 当图标', () => {
    expect(search).not.toContain('🔍')
    expect(search).toMatch(/\.empty-icon\s*\{[^}]*color:\s*var\(--ink-ghost\)/)
    expect(search).toMatch(/\.empty-icon\s*\{[^}]*width:\s*44px/)
  })

  it('骨架屏用全局基元而不是自己画一遍', () => {
    expect(search).not.toContain('@keyframes shimmer')
    expect(search).not.toContain('background-size: 400%')
    expect(theme).toMatch(/\.skeleton\s*\{/)
    expect(search).toMatch(/\.line\s*\{[^}]*border-radius:\s*var\(--radius-xs\)/)
  })

  it('该按的都有按压，且只有一种表达', () => {
    for (const cls of ['back tap', 'clear tap', 'recent-chip tap', 'more tap', 'retry tap', 'clear-recent tap']) {
      expect(search).toContain(cls)
    }
    // 换底色的 active 写法不该再有
    expect(search).not.toContain('.recent-chip:active')
    expect(search).not.toContain('.clear-recent:active')
  })

  it('圆角与行高与首页对齐', () => {
    expect(search).not.toContain('border-radius: 999px')
    expect(search).toMatch(/\.title\s*\{[^}]*margin-top:\s*9px/)
    expect(search).toMatch(/\.title\s*\{[^}]*line-height:\s*1\.35/)
    expect(home).toMatch(/\.title\s*\{[^}]*line-height:\s*1\.35/)
  })
})