import { describe, expect, it } from 'vitest'
import {
  MAX_RANGE_DAYS,
  clampRange,
  dateStr,
  rangeDays,
  recentRange,
  secLabel,
  toQuery,
  todayStr,
  validateRange,
} from '../playLogQuery'

const NOW = new Date(2026, 11, 12, 15, 30) // 2026-12-12 15:30 本地时间

describe('playLogQuery', () => {
  it('dateStr 用本地日期并补零', () => {
    expect(dateStr(new Date(2026, 0, 5))).toBe('2026-01-05')
    expect(todayStr(NOW)).toBe('2026-12-12')
  })

  it('recentRange 默认近 7 天且含今天', () => {
    expect(recentRange(7, NOW)).toEqual(['2026-12-06', '2026-12-12'])
    expect(rangeDays(recentRange(7, NOW))).toBe(7)
  })

  it('recentRange 跨月正确', () => {
    expect(recentRange(7, new Date(2026, 0, 3))).toEqual(['2025-12-28', '2026-01-03'])
  })

  it('clampRange 把未来日期夹到今天', () => {
    expect(clampRange(['2026-12-01', '2026-12-20'], NOW)).toEqual(['2026-12-01', '2026-12-12'])
    expect(clampRange(['2026-12-20', '2026-12-25'], NOW)).toEqual(['2026-12-12', '2026-12-12'])
    expect(clampRange([], NOW)).toEqual([])
  })

  it('validateRange 拦住空、颠倒与超宽', () => {
    expect(validateRange([])).toBe('请选择日期范围')
    expect(validateRange(['2026-12-12', '2026-12-01'])).toBe('开始日期不能晚于结束日期')
    expect(validateRange(['2026-09-01', '2026-12-12'])).toContain(`${MAX_RANGE_DAYS}`)
    expect(validateRange(['2026-09-12', '2026-12-12'])).toBeNull()
    expect(validateRange(['2026-12-12', '2026-12-12'])).toBeNull()
  })

  it('toQuery 丢掉空值与非法 finished', () => {
    const params = toQuery({ range: ['2026-12-06', '2026-12-12'], page: 1, size: 20 })
    expect(params).toEqual({ dateFrom: '2026-12-06', dateTo: '2026-12-12', page: 1, size: 20 })

    expect(toQuery({ range: [], finished: 1, dramaId: 9301, uid: 28 })).toEqual({
      dramaId: 9301,
      uid: 28,
      finished: 1,
    })

    expect(toQuery({ range: [], finished: 5 })).toEqual({})
  })

  it('secLabel 秒转 mm:ss', () => {
    expect(secLabel(0)).toBe('00:00')
    expect(secLabel(65)).toBe('01:05')
    expect(secLabel(600)).toBe('10:00')
    expect(secLabel(-3)).toBe('00:00')
  })
})