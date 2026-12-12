import { describe, expect, it } from 'vitest'
import { ratioFromClientX, secondsFromRatio, seekSeconds } from './seek'

const rect = { left: 100, width: 200 }

describe('ratioFromClientX', () => {
  it('左边界为 0、中点为 0.5、右边界为 1', () => {
    expect(ratioFromClientX(rect, 100)).toBe(0)
    expect(ratioFromClientX(rect, 200)).toBe(0.5)
    expect(ratioFromClientX(rect, 300)).toBe(1)
  })

  it('越界夹取，不返回负数或超过 1', () => {
    expect(ratioFromClientX(rect, -50)).toBe(0)
    expect(ratioFromClientX(rect, 9999)).toBe(1)
  })

  it('宽度为 0 时返回 0（不会除零）', () => {
    expect(ratioFromClientX({ left: 0, width: 0 }, 50)).toBe(0)
  })

  it('NaN 坐标返回 0', () => {
    expect(ratioFromClientX(rect, Number.NaN)).toBe(0)
  })
})

describe('secondsFromRatio', () => {
  it('比例乘时长', () => {
    expect(secondsFromRatio(0.5, 120)).toBe(60)
  })

  it('比例越界夹取', () => {
    expect(secondsFromRatio(-1, 120)).toBe(0)
    expect(secondsFromRatio(3, 120)).toBe(120)
  })

  it('时长非法时返回 0，不产生 NaN', () => {
    expect(secondsFromRatio(0.5, 0)).toBe(0)
    expect(secondsFromRatio(0.5, Number.NaN)).toBe(0)
    expect(secondsFromRatio(Number.NaN, 120)).toBe(0)
  })
})

describe('seekSeconds', () => {
  it('指针在中间 → 时长一半', () => {
    expect(seekSeconds(rect, 200, 90)).toBe(45)
  })

  it('指针在右外侧 → 时长末尾', () => {
    expect(seekSeconds(rect, 500, 90)).toBe(90)
  })
})
