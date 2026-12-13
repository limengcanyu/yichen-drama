import { describe, expect, it } from 'vitest'
import { formatUnlocks, formatYuan, segmentLabel, windowLabel } from '../segments'

describe('formatYuan', () => {
  it('分转元保留两位', () => {
    expect(formatYuan(0)).toBe('¥0')
    expect(formatYuan(1)).toBe('¥0.01')
    expect(formatYuan(1200)).toBe('¥12.00')
  })

  it('上万元缩写成万元，避免表格里一列太长', () => {
    expect(formatYuan(999999)).toBe('¥9999.99')
    expect(formatYuan(1000000)).toBe('1.0 万元')
    expect(formatYuan(1234500)).toBe('1.2 万元')
  })

  it('负数与非法值不产生 NaN', () => {
    expect(formatYuan(-100)).toBe('¥0')
    expect(formatYuan(Number.NaN)).toBe('¥0')
  })
})

describe('formatUnlocks', () => {
  it('整数不补零，小数保留两位', () => {
    expect(formatUnlocks(0)).toBe('0')
    expect(formatUnlocks(2)).toBe('2')
    expect(formatUnlocks(1.5)).toBe('1.50')
    expect(formatUnlocks(2.25)).toBe('2.25')
  })

  it('负数与非法值归零', () => {
    expect(formatUnlocks(-1)).toBe('0')
    expect(formatUnlocks(Number.NaN)).toBe('0')
  })
})

describe('windowLabel', () => {
  it('0 是全站累计，正数是近 N 天', () => {
    expect(windowLabel(0)).toBe('全站累计')
    expect(windowLabel(7)).toBe('近 7 天')
    expect(windowLabel(30)).toBe('近 30 天')
  })

  it('负数与非法值不崩，回落成累计文案', () => {
    expect(windowLabel(-1)).toBe('全站累计')
    expect(windowLabel(Number.NaN)).toBe('全站累计')
  })
})

describe('segmentLabel', () => {
  it('10 个分群 key 都有中文名', () => {
    expect(segmentLabel('free')).toBe('未付费')
    expect(segmentLabel('t2')).toBe('10–49.99 元')
    expect(segmentLabel('t4')).toBe('100 元+')
    expect(segmentLabel('silent')).toContain('沉默')
    expect(segmentLabel('free_viewer')).toBe('只看不付')
    expect(segmentLabel('topup_idle')).toBe('充值未消费')
    expect(segmentLabel('light_payer')).toContain('轻度付费')
    expect(segmentLabel('heavy_payer')).toContain('重度付费')
  })

  it('未知 key 原样返回，不显示 undefined', () => {
    expect(segmentLabel('vip')).toBe('vip')
  })
})
