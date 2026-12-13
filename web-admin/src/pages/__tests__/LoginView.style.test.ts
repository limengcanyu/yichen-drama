import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

// jsdom 环境下 import.meta.url 不是 file: 协议，按包根目录定位
const src = readFileSync(resolve(process.cwd(), 'src/pages/LoginView.vue'), 'utf8')

const wrapperBlock = /\.el-input__wrapper\)?\s*\{([\s\S]*?)\n\}/.exec(src)?.[1] ?? ''
const wrapperBg = /background:\s*(#[0-9a-fA-F]{6})/.exec(wrapperBlock)?.[1]?.toLowerCase()
const autofillBg = /box-shadow:\s*0 0 0 1000px\s*(#[0-9a-fA-F]{6})\s*inset/i.exec(src)?.[1]?.toLowerCase()

describe('登录页输入框材质', () => {
  it('自动填充色和输入框底色是同一个值', () => {
    expect(wrapperBg).toBeTruthy()
    expect(autofillBg).toBe(wrapperBg)
  })

  it('自动填充时文字仍为浅色', () => {
    expect(src).toContain('-webkit-text-fill-color: #eef2fa')
  })

  it('输入框不用半透明白铺底', () => {
    expect(wrapperBlock).not.toMatch(/background:\s*rgba\(/)
  })

  it('输入框左右内边距交给 inner，自动填充才能铺满', () => {
    expect(wrapperBlock).toContain('padding: 1px 0')
  })
})
