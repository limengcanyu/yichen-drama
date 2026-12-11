import { describe, expect, it, vi } from 'vitest'
import { resumeSeekAt, useProgressReporter } from './useProgressReporter'

function fakeClock(start = 1_000_000) {
  let t = start
  return {
    now: () => t,
    advance: (ms: number) => {
      t += ms
    }
  }
}

const base = { dramaId: 9301, episodeNo: 1, positionSec: 12.7, durationSec: 120 }

describe('useProgressReporter', () => {
  it('播放中 10 秒内只报一次', () => {
    const clock = fakeClock()
    const send = vi.fn()
    const reporter = useProgressReporter({ send, now: clock.now })

    expect(reporter.tick(base)).toBe(true)
    clock.advance(5_000)
    expect(reporter.tick(base)).toBe(false)
    clock.advance(5_100)
    expect(reporter.tick(base)).toBe(true)

    expect(send).toHaveBeenCalledTimes(2)
  })

  it('flush 无视节流，暂停/播完/换集都能立刻报', () => {
    const clock = fakeClock()
    const send = vi.fn()
    const reporter = useProgressReporter({ send, now: clock.now })

    reporter.tick(base)
    clock.advance(1_000)
    expect(reporter.flush({ ...base, positionSec: 30 })).toBe(true)
    expect(send).toHaveBeenLastCalledWith(expect.objectContaining({ positionSec: 30 }))
    expect(send).toHaveBeenCalledTimes(2)
  })

  it('没有时长时不发（元数据还没到，位置不可信）', () => {
    const send = vi.fn()
    const reporter = useProgressReporter({ send, now: () => 0 })

    expect(reporter.tick({ ...base, durationSec: 0 })).toBe(false)
    expect(reporter.flush({ ...base, durationSec: 0 })).toBe(false)
    expect(send).not.toHaveBeenCalled()
  })

  it('位置与时长向下取整，负值夹到 0', () => {
    const send = vi.fn()
    const reporter = useProgressReporter({ send, now: () => 0 })

    reporter.tick(base)
    expect(send).toHaveBeenCalledWith({ dramaId: 9301, episodeNo: 1, positionSec: 12, durationSec: 120 })

    reporter.reset()
    reporter.tick({ ...base, positionSec: -3.4, durationSec: 99.9 })
    expect(send).toHaveBeenLastCalledWith(expect.objectContaining({ positionSec: 0, durationSec: 99 }))
  })

  it('reset 后新一集第一秒就能报', () => {
    const clock = fakeClock()
    const send = vi.fn()
    const reporter = useProgressReporter({ send, now: clock.now })

    reporter.tick(base)
    clock.advance(500)
    expect(reporter.tick({ ...base, episodeNo: 2 })).toBe(false)

    reporter.reset()
    expect(reporter.tick({ ...base, episodeNo: 2 })).toBe(true)
  })

  it('发送失败不冒泡（上报不该打断播放）', async () => {
    const send = vi.fn().mockRejectedValue(new Error('网络炸了'))
    const reporter = useProgressReporter({ send, now: () => 0 })

    expect(() => reporter.tick(base)).not.toThrow()
    await Promise.resolve()
    expect(send).toHaveBeenCalledTimes(1)
  })
})

describe('resumeSeekAt', () => {
  it('入口集用服务端续播点，并消耗掉 pending', () => {
    const result = resumeSeekAt({ resumePending: true, currentNo: 1, entryNo: 1, resumeAt: 42 })
    expect(result).toEqual({ seek: 42, resumePending: false })
  })

  it('非入口集不续播，pending 留着给入口集', () => {
    const result = resumeSeekAt({ resumePending: true, currentNo: 3, entryNo: 1, resumeAt: 42 })
    expect(result).toEqual({ seek: 0, resumePending: true })
  })

  it('已经续播过一次，之后回到入口集也从头播', () => {
    const result = resumeSeekAt({ resumePending: false, currentNo: 1, entryNo: 1, resumeAt: 42 })
    expect(result).toEqual({ seek: 0, resumePending: false })
  })

  it('显式指定起点优先（换集、过期重签都走这条）', () => {
    const result = resumeSeekAt({
      explicitStart: 18,
      resumePending: true,
      currentNo: 1,
      entryNo: 1,
      resumeAt: 42
    })
    expect(result).toEqual({ seek: 18, resumePending: true })
  })

  it('服务端没给 resumeAt 时从 0 开始', () => {
    const result = resumeSeekAt({ resumePending: true, currentNo: 2, entryNo: 2 })
    expect(result).toEqual({ seek: 0, resumePending: false })
  })
})