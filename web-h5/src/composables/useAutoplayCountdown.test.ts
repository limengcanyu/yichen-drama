import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { useAutoplayCountdown } from './useAutoplayCountdown'

describe('useAutoplayCountdown', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('3 秒后触发一次 onFire，剩余归 0', () => {
    const onFire = vi.fn()
    const c = useAutoplayCountdown({ onFire })

    c.start()
    expect(c.active.value).toBe(true)
    expect(c.remaining.value).toBe(3)

    vi.advanceTimersByTime(1000)
    expect(c.remaining.value).toBe(2)
    vi.advanceTimersByTime(1000)
    expect(c.remaining.value).toBe(1)
    expect(onFire).not.toHaveBeenCalled()

    vi.advanceTimersByTime(1000)
    expect(onFire).toHaveBeenCalledTimes(1)
    expect(c.active.value).toBe(false)
    expect(c.remaining.value).toBe(0)
  })

  it('取消后推进时间也不触发', () => {
    const onFire = vi.fn()
    const c = useAutoplayCountdown({ onFire })

    c.start()
    vi.advanceTimersByTime(1000)
    c.cancel()
    expect(c.active.value).toBe(false)

    vi.advanceTimersByTime(5000)
    expect(onFire).not.toHaveBeenCalled()
  })

  it('重复 start 重置计数，旧的不会提前触发', () => {
    const onFire = vi.fn()
    const c = useAutoplayCountdown({ onFire })

    c.start()
    vi.advanceTimersByTime(2000)
    c.start()
    expect(c.remaining.value).toBe(3)

    vi.advanceTimersByTime(2000)
    expect(onFire).not.toHaveBeenCalled()

    vi.advanceTimersByTime(1000)
    expect(onFire).toHaveBeenCalledTimes(1)
  })

  it('触发后再次 start 仍能再次触发', () => {
    const onFire = vi.fn()
    const c = useAutoplayCountdown({ onFire })

    c.start()
    vi.advanceTimersByTime(3000)
    c.start()
    vi.advanceTimersByTime(3000)

    expect(onFire).toHaveBeenCalledTimes(2)
  })

  it('可自定义秒数', () => {
    const onFire = vi.fn()
    const c = useAutoplayCountdown({ onFire, seconds: 5 })

    c.start()
    expect(c.remaining.value).toBe(5)
    vi.advanceTimersByTime(5000)
    expect(onFire).toHaveBeenCalledTimes(1)
  })
})
