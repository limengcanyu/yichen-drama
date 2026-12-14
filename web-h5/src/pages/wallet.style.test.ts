/**
 * P14-05-02 钱包页守卫
 *
 * 钱包是全站唯一「金色」的页面，毛病是「同一个金色长了五套写法」。
 * 所以守的是：金色只有三个来源、字符图标清零、骨架屏不重复实现。
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const read = (p: string) => readFileSync(resolve(here, p), 'utf8')

const wallet = read('./WalletView.vue')
const theme = read('../styles/theme.css')

const rule = (source: string, selector: string) =>
  source.match(new RegExp(`\\${selector}\\s*\\{[^}]*\\}`))?.[0] ?? ''

describe('钱包页', () => {
  it('不再拿字符当图标', () => {
    for (const ch of ['‹', '✕', '✓', '🪙']) {
      expect(wallet).not.toContain(ch)
    }
    expect(wallet).toContain('class="guest-icon"')
    expect((wallet.match(/<svg/g) || []).length).toBeGreaterThanOrEqual(4)
  })

  it('返回箭头与详情页同款', () => {
    expect(wallet).toMatch(/\.back\s*\{[^}]*border-radius:\s*50%/)
    expect(wallet).toMatch(/\.back\s*\{[^}]*backdrop-filter:\s*blur\(10px\)/)
    expect(wallet).toMatch(/\.back svg\s*\{[^}]*width:\s*18px/)
  })

  it('金色只有三个来源', () => {
    for (const token of ['--gold-grad', '--gold-ink', '--gold-line']) {
      expect(theme).toContain(token)
    }
    expect(wallet).toMatch(/\.recharge\s*\{[^}]*background:\s*var\(--gold-grad\)/)
    expect(wallet).toMatch(/\.recharge\s*\{[^}]*color:\s*var\(--gold-ink\)/)
    expect(wallet).toMatch(/\.balance-card\s*\{[^}]*border:\s*1px solid var\(--gold-line\)/)
    // 手写的金色不该再出现
    expect(wallet).not.toContain('rgba(255, 192, 70, 0.22)')
    expect(wallet).not.toContain('#1e1a12')
    expect(wallet).not.toContain('#ffd479')
    expect(wallet).not.toContain('#241a06')
  })

  it('套餐选中态一眼能看出来', () => {
    expect(wallet).toMatch(/\.pkg\.active\s*\{[^}]*border-color:\s*var\(--gold\)/)
    expect(wallet).toMatch(/\.pkg\.active\s*\{[^}]*background:\s*var\(--gold-soft\)/)
    expect(wallet).toMatch(/\.pkg-check svg\s*\{[^}]*width:\s*12px/)
  })

  it('抽屉与遮罩走令牌', () => {
    expect(wallet).toContain('border-radius: var(--radius-l) var(--radius-l) 0 0')
    expect(wallet).toMatch(/\.sheet-mask\s*\{[^}]*background:\s*var\(--overlay\)/)
    expect(wallet).not.toContain('rgba(0, 0, 0, 0.6)')
  })

  it('骨架屏用全局基元而不是自己画一遍', () => {
    expect(wallet).not.toContain('@keyframes shimmer')
    expect(wallet).toMatch(/\.skeleton\.line\s*\{[^}]*height:\s*13px/)
    expect(theme).toMatch(/\.skeleton\s*\{/)
  })

  it('该按的东西都有按压', () => {
    expect(wallet).toMatch(/class="recharge tap"/)
    expect(wallet).toMatch(/class="pkg tap"/)
    expect(wallet).toMatch(/class="more tap"/)
    expect(wallet).not.toContain('scale(')
  })

  it('危险色全站只有一个', () => {
    expect(theme).toContain('--danger:')
    expect(wallet).toMatch(/\.sheet-hint\s*\{[^}]*color:\s*var\(--danger\)/)
    expect(wallet).not.toContain('#ff8a7a')
    expect(rule(theme, '.btn')).not.toContain('--danger')
  })

  it('圆角不再写死', () => {
    expect(wallet).not.toContain('border-radius: 999px')
    expect(wallet).toMatch(/\.recharge\s*\{[^}]*border-radius:\s*var\(--radius-pill\)/)
  })
})