/**
 * P14-01 设计令牌守卫
 *
 * theme.css 是跨页面的契约：颜色 / 层次 / 动效只在这里定义一次。
 * 这组断言守的是「契约还在、旧名没被删、降级没被漏」，不是具体像素。
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const theme = readFileSync(resolve(here, '../theme.css'), 'utf8')
const app = readFileSync(resolve(here, '../../App.vue'), 'utf8')

describe('观众端设计令牌', () => {
  it('表面四级、阴影三档、动效三档都在', () => {
    for (const name of [
      '--surface:',
      '--surface-2:',
      '--surface-3:',
      '--surface-glass:',
      '--elev-1:',
      '--elev-2:',
      '--elev-3:',
      '--dur-fast:',
      '--dur:',
      '--dur-slow:',
      '--ease-out:'
    ]) {
      expect(theme).toContain(name)
    }
  })

  it('旧变量名保留，--shadow-card 指向 --elev-2', () => {
    expect(theme).toMatch(/--bg:\s*#08080a/)
    expect(theme).toMatch(/--radius-m:\s*14px/)
    expect(theme).toMatch(/--shadow-card:\s*var\(--elev-2\)/)
    expect(theme).toContain('--accent-soft:')
    expect(theme).toContain('--gold:')
  })

  it('主色渐变引用 token 而不是再写一遍色值', () => {
    expect(theme).toMatch(/--accent-grad:\s*linear-gradient\([^)]*var\(--accent-hi\)/)
    expect(theme).not.toMatch(/--accent-grad:[^;]*#ff3b5c/)
  })

  it('噪点是内联 SVG 纹理，不外链图片', () => {
    expect(theme).toContain("data:image/svg+xml")
    expect(theme).toContain('feTurbulence')
    expect(theme).not.toMatch(/--noise:\s*url\("?https?:/)
  })

  it('有焦点环与动效降级', () => {
    expect(theme).toMatch(/:focus-visible\s*\{[^}]*outline:\s*2px solid var\(--accent\)/)
    expect(theme).toMatch(/@media \(prefers-reduced-motion: reduce\)/)
    expect(theme).toMatch(/transition-duration:\s*0\.01ms !important/)
  })

  it('App.vue 换成渐变底并挂噪点层', () => {
    expect(app).toMatch(/\.screen\s*\{[^}]*background:\s*var\(--bg-grad\)/)
    expect(app).toMatch(/\.screen::after\s*\{[^}]*background-image:\s*var\(--noise\)/)
    expect(app).toMatch(/\.screen::after\s*\{[^}]*pointer-events:\s*none/)
  })
})