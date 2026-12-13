import { describe, expect, it } from 'vitest'
import { axisLabels, chartPoints, kpiMoney, linePoints, niceMax, percent, smoothPath } from '../dashboard'

describe('dashboard 换算与坐标', () => {
  it('完播率转百分比', () => {
    expect(percent(0.625)).toBe('62.5%')
    expect(percent(1)).toBe('100%')
    expect(percent(0)).toBe('0%')
    expect(percent(0.3333)).toBe('33.3%')
    expect(percent(null)).toBe('0%')
  })

  it('金额分转元带千分位', () => {
    expect(kpiMoney(123400)).toBe('¥1,234.00')
    expect(kpiMoney(0)).toBe('¥0.00')
    expect(kpiMoney(1)).toBe('¥0.01')
    expect(kpiMoney(null)).toBe('¥0.00')
  })

  it('日期轴标签末端为今天', () => {
    expect(axisLabels(['2026-12-09', '2026-12-10', '2026-12-11'])).toEqual(['12-09', '12-10', '今天'])
  })

  it('30 天轴标签抽稀，不再挤压', () => {
    const dates = Array.from({ length: 30 }, (_, i) => `2026-11-${String(i + 1).padStart(2, '0')}`)
    const labels = axisLabels(dates)
    expect(labels).toHaveLength(30)
    expect(labels.filter((l) => l !== '')).toHaveLength(7)
    expect(labels[29]).toBe('今天')
    expect(labels[0]).toBe('11-01')
  })

  it('空序列返回空标签', () => {
    expect(axisLabels([])).toEqual([])
  })

  it('空序列不产生坐标', () => {
    expect(linePoints([], 100, 50)).toBe('')
  })

  it('全 0 贴底画水平线，不出 NaN', () => {
    const points = linePoints([0, 0, 0], 100, 50)
    expect(points).toBe('0.0,50.0 100.0,50.0')
    expect(points).not.toContain('NaN')
  })

  it('单点居中且峰值贴顶', () => {
    expect(linePoints([5], 100, 50)).toBe('50.0,0.0')
    expect(linePoints([0], 100, 50)).toBe('50.0,50.0')
  })

  it('峰值贴顶，其余按比例', () => {
    expect(linePoints([0, 10], 100, 50)).toBe('0.0,50.0 100.0,0.0')
  })

  it('刻度上限取好看的整数', () => {
    expect(niceMax([0])).toBe(1)
    expect(niceMax([37])).toBe(50)
    expect(niceMax([120])).toBe(150)
    expect(niceMax([8])).toBe(10)
  })
})

describe('chartPoints / smoothPath', () => {
  it('坐标首尾贴边，全 0 贴底', () => {
    expect(chartPoints([], 100, 50)).toEqual([])
    const pts = chartPoints([0, 10, 5], 100, 50)
    expect(pts).toHaveLength(3)
    expect(pts[0]).toEqual({ x: 0, y: 50 })
    expect(pts[1].y).toBe(0)
    expect(pts[2].x).toBe(100)
  })

  it('单点居中，不会除零', () => {
    expect(chartPoints([0], 100, 50)).toEqual([{ x: 50, y: 50 }])
    expect(chartPoints([10], 100, 50)).toEqual([{ x: 50, y: 0 }])
  })

  it('平滑路径按点段数生成贝塞尔，且无 NaN', () => {
    const d = smoothPath([0, 8, 2, 10, 4], 100, 40)
    expect(d.startsWith('M ')).toBe(true)
    expect(d.split(' C ')).toHaveLength(5)
    expect(d).not.toContain('NaN')
    expect(d).not.toContain('Infinity')
  })

  it('全 0 退回一条贴底线', () => {
    expect(smoothPath([0, 0, 0], 100, 40)).toBe('M 0 40.0 L 100.0 40.0')
    expect(smoothPath([], 100, 40)).toBe('')
  })
})
