import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  checkVideoFile,
  extOf,
  formatDuration,
  formatTime,
  MAX_UPLOAD_BYTES,
  relativeTime,
} from '../format'

describe('formatTime', () => {
  it('毫秒转本地时间', () => {
    const ms = new Date(2026, 0, 2, 9, 5).getTime()
    expect(formatTime(ms)).toBe('2026-01-02 09:05')
  })

  it('空值和非法值显示 -', () => {
    expect(formatTime(undefined)).toBe('-')
    expect(formatTime(0)).toBe('-')
    expect(formatTime(Number.NaN)).toBe('-')
  })
})

describe('checkVideoFile', () => {
  const make = (name: string, size: number, type = 'video/mp4') => {
    const file = new File(['x'], name, { type })
    Object.defineProperty(file, 'size', { value: size })
    return file
  }

  it('正常 mp4 通过', () => {
    expect(checkVideoFile(make('a.mp4', 1024)).ok).toBe(true)
  })

  it('非 mp4 拒绝', () => {
    const r = checkVideoFile(make('a.mov', 1024, 'video/quicktime'))
    expect(r.ok).toBe(false)
    expect(r.message).toContain('mp4')
  })

  it('超过 500MB 拒绝', () => {
    const r = checkVideoFile(make('a.mp4', MAX_UPLOAD_BYTES + 1))
    expect(r.ok).toBe(false)
    expect(r.message).toContain('500MB')
  })
})

describe('extOf/formatDuration', () => {
  it('取扩展名', () => {
    expect(extOf('A.MP4')).toBe('mp4')
    expect(extOf('noext')).toBe('noext')
  })

  it('时长格式化', () => {
    expect(formatDuration(0)).toBe('-')
    expect(formatDuration(9)).toBe('0:09')
    expect(formatDuration(125)).toBe('2:05')
  })
})

describe('relativeTime', () => {
  const now = new Date(2026, 4, 1, 12, 0).getTime()

  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(now)
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('一分钟内算刚刚', () => {
    expect(relativeTime(now - 30_000)).toBe('刚刚')
    expect(relativeTime(now + 5_000)).toBe('刚刚')
  })

  it('小时与天', () => {
    expect(relativeTime(now - 12 * 60_000)).toBe('12 分钟前')
    expect(relativeTime(now - 5 * 3600_000)).toBe('5 小时前')
    expect(relativeTime(now - 3 * 86400_000)).toBe('3 天前')
  })

  it('超过一个月退回日期', () => {
    const old = new Date(2025, 0, 20, 8, 30).getTime()
    expect(relativeTime(old)).toBe('2025-01-20')
  })

  it('空值和非法值仍然是 -', () => {
    expect(relativeTime(undefined)).toBe('-')
    expect(relativeTime(null)).toBe('-')
    expect(relativeTime(0)).toBe('-')
  })
})
