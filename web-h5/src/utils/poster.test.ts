import { describe, expect, it } from 'vitest'
import { posterSources } from './poster'

describe('posterSources', () => {
  it('有 coverUrl 时只用远端地址，不猜 webp 后缀', () => {
    const s = posterSources(9301, 'https://cdn.example.com/c/9301.jpg?sign=abc')
    expect(s.src).toBe('https://cdn.example.com/c/9301.jpg?sign=abc')
    expect(s.webpSrc).toBeNull()
  })

  it('没有 coverUrl 时回落到本地兜底图，并给出对应的 webp', () => {
    const s = posterSources(9304)
    expect(s.src).toBe('/covers/9304.jpg')
    expect(s.webpSrc).toBe('/covers/9304.webp')
  })

  it('coverUrl 为空串按未设置处理', () => {
    const s = posterSources(9306, '')
    expect(s.src).toBe('/covers/9306.jpg')
    expect(s.webpSrc).toBe('/covers/9306.webp')
  })

  it('coverUrl 为 null 同样回落', () => {
    const s = posterSources(9302, null)
    expect(s.webpSrc).toBe('/covers/9302.webp')
  })
})