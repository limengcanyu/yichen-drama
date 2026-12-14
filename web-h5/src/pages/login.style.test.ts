/**
 * P14-05-03 登录页守卫
 *
 * 登录页是唯一有表单校验的一页：守的是「底色只有一个来源」「错误态与焦点态分得开」
 * 「提示出现时布局不跳」。
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const read = (p: string) => readFileSync(resolve(here, p), 'utf8')

const login = read('./LoginView.vue')
const theme = read('../styles/theme.css')

describe('登录页', () => {
  it('不再自己画一遍背景', () => {
    expect(login).not.toContain('radial-gradient(circle at 20% 0%')
    expect(login).not.toContain('90, 110, 255')
    // 品牌页那束光只从 --accent-soft 取
    expect(login).toMatch(/\.login::before\s*\{[^}]*var\(--accent-soft\)/)
  })

  it('输入框比页面亮一档，焦点有环', () => {
    expect(login).toMatch(/\.input-wrap\s*\{[^}]*background:\s*var\(--surface-2\)/)
    expect(login).toMatch(/\.input-wrap:focus-within\s*\{[^}]*border-color:\s*var\(--accent\)/)
    expect(login).toMatch(/\.input-wrap:focus-within\s*\{[^}]*box-shadow:\s*0 0 0 3px var\(--accent-soft\)/)
    expect(login).not.toContain('rgba(255, 45, 85, 0.55)')
  })

  it('错误态与焦点态分得开', () => {
    // 只换描边颜色不够：--danger 与 --accent 同为红系，错误态要带淡红底
    expect(login).toMatch(/\.input-wrap\.bad[\s\S]{0,160}border-color:\s*var\(--danger\)/)
    expect(login).toMatch(/\.input-wrap\.bad[\s\S]{0,160}background:\s*var\(--danger-soft\)/)
    expect(theme).toContain('--danger-soft:')
  })

  it('手机号失焦才判错', () => {
    expect(login).toContain('const phoneBad = computed')
    expect(login).toMatch(/@blur="blurPhone"/)
    expect(login).toMatch(/@input="onPhoneInput"/)
    expect(login).toMatch(/:class="\{ bad: phoneBad \}"/)
  })

  it('获取验证码是个按钮，不是一行粉字', () => {
    expect(login).toMatch(/\.code-btn\s*\{[^}]*border-radius:\s*var\(--radius-pill\)/)
    expect(login).toMatch(/\.code-btn\s*\{[^}]*background:\s*var\(--accent-soft\)/)
    expect(login).toContain('class="code-btn tap"')
  })

  it('提示占固定一行，出现时不推挤布局', () => {
    expect(login).toContain('class="hint-line"')
    expect(login).not.toMatch(/<p v-if="error" class="error">/)
    expect(login).not.toMatch(/<p v-else-if="tip" class="tip">/)
    expect(login).toMatch(/\.hint-line\s*\{[^}]*min-height:\s*17px/)
  })

  it('错误色与成功色收进令牌', () => {
    expect(login).not.toContain('#ff7a90')
    expect(login).not.toContain('#4ade80')
    expect(login).toMatch(/\.hint-line\.is-error\s*\{[^}]*var\(--danger\)/)
    expect(login).toMatch(/\.hint-line\.is-tip\s*\{[^}]*var\(--success\)/)
  })

  it('返回钮与详情页、钱包页同位置', () => {
    expect(login).toMatch(/\.icon\s*\{[^}]*position:\s*absolute/)
    expect(login).toMatch(/\.icon\s*\{[^}]*top:\s*14px/)
    expect(login).toMatch(/\.icon\s*\{[^}]*left:\s*14px/)
    expect(login).toMatch(/\.icon\s*\{[^}]*backdrop-filter:\s*blur\(10px\)/)
  })

  it('圆角与按压都接回基元', () => {
    expect(login).not.toContain('border-radius: 999px')
    expect(login).toMatch(/\.mark\s*\{[^}]*var\(--accent-grad\)/)
    expect(login).toContain('class="check tap"')
  })
})