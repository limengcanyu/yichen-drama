/**
 * P14-05-01「我的」页守卫
 *
 * 这一页的毛病是「每个元素各造一套颜色、圆角、按压」，
 * 所以守的不是某个像素值，而是「有没有接回令牌与基元」。
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const read = (p: string) => readFileSync(resolve(here, p), 'utf8')

const me = read('./MeView.vue')
const theme = read('../styles/theme.css')

describe('我的页', () => {
  it('补上了与其他三页同款的吸顶头', () => {
    expect(me).toContain('class="top"')
    expect(me).toMatch(/\.top\s*\{[^}]*position:\s*sticky/)
    expect(me).toMatch(/\.top\s*\{[^}]*background:\s*var\(--head-bg\)/)
    expect(me).toMatch(/\.top\s*\{[^}]*backdrop-filter:\s*blur\(10px\)/)
  })

  it('不再拿 emoji 当图标', () => {
    for (const ch of ['🪙', '🍿', '🔖', '›']) {
      expect(me).not.toContain(ch)
    }
    // 金币、箭头、两个空态、未登录头像都是 SVG
    expect(me).toContain('class="wallet-icon"')
    expect(me).toContain('class="wallet-arrow"')
    expect((me.match(/class="empty-icon"/g) || []).length).toBe(2)
  })

  it('金色只有一个来源', () => {
    expect(me).toMatch(/\.wallet-icon\s*\{[^}]*color:\s*var\(--gold\)/)
    expect(me).toMatch(/\.wallet-card\s*\{[^}]*var\(--gold-soft\)/)
    // 手写的金色底与描边不该再出现
    expect(me).not.toContain('rgba(255, 192, 70, 0.14)')
    expect(me).not.toContain('rgba(255, 192, 70, 0.22)')
  })

  it('头像走主色渐变，不再手写色阶', () => {
    expect(me).toMatch(/\.avatar\s*\{[^}]*background:\s*var\(--accent-grad\)/)
    expect(me).not.toContain('#ff3b5c')
    expect(me).not.toContain('#b3163c')
  })

  it('tab 选中态与首页 chip 同源', () => {
    expect(me).toMatch(/\.tab\.active\s*\{[^}]*background:\s*var\(--accent-grad\)/)
    expect(me).not.toMatch(/\.tab\.active\s*\{[^}]*rgba\(255, 255, 255, 0\.1\)/)
  })

  it('按压统一挂 .tap，不再自己写 scale', () => {
    expect(me).toContain('class="item tap"')
    expect(me).toContain('class="wallet-card tap"')
    expect(me).toContain('class="logout tap"')
    expect(me).toContain('class="fav-main tap"')
    expect(me).not.toContain('scale(0.99)')
  })

  it('进度条与播放圆钮接回令牌', () => {
    expect(me).toMatch(/\.progress span\s*\{[^}]*var\(--accent-grad\)/)
    expect(me).toMatch(/\.play\s*\{[^}]*var\(--surface-glass\)/)
  })

  it('圆角与灰色收口，没有裸数值和硬编码灰', () => {
    expect(me).not.toContain('border-radius: 999px')
    expect(me).not.toContain('#5f5f68')
    expect(me).not.toContain('#44444c')
    expect(me).toMatch(/\.footer\s*\{[^}]*var\(--ink-ghost\)/)
  })

  it('提示条的浅粉文字走新增的 --accent-ink', () => {
    expect(theme).toContain('--accent-ink:')
    expect(me).toMatch(/\.fav-hint\s*\{[^}]*var\(--accent-ink\)/)
  })
})