import { describe, expect, it } from 'vitest'
import {
  funnelSteps,
  funnelWidth,
  hasNoEvents,
  memberWidth,
} from '../collectionInsight'

describe('专题效果页的换算', () => {
  it('漏斗条相对第一步，0 基给 0，超过基数封顶 100', () => {
    expect(funnelWidth(10, 100)).toBe('10.0%')
    expect(funnelWidth(0, 100)).toBe('0%')
    expect(funnelWidth(5, 0)).toBe('0%')
    expect(funnelWidth(120, 100)).toBe('100.0%')
  })

  it('成员条相对点击最多的那一行，全 0 时不产生 NaN', () => {
    expect(memberWidth(3, 6)).toBe('50.0%')
    expect(memberWidth(0, 6)).toBe('0%')
    expect(memberWidth(0, 0)).toBe('0%')
  })

  it('三个事件全 0 才算「没有埋点」，有进入没点击不算', () => {
    expect(hasNoEvents({ shows: 0, views: 0, clicks: 0 })).toBe(true)
    expect(hasNoEvents({ shows: 0, views: 1, clicks: 0 })).toBe(false)
    expect(hasNoEvents({ shows: 0, views: 0, clicks: 2 })).toBe(false)
  })

  it('四段顺序固定：曝光、进入、点剧、点过且看过', () => {
    const steps = funnelSteps({
      shows: 6,
      views: 4,
      clicks: 2,
      showUsers: 5,
      viewUsers: 3,
      clickUsers: 2,
      playUsers: 1,
    })
    expect(steps.map((s) => s.key)).toEqual(['shows', 'views', 'clicks', 'play'])
    expect(steps.map((s) => s.value)).toEqual([6, 4, 2, 1])
    expect(steps[3].unit).toBe('人')
    expect(steps[3].users).toBe(1)
  })
})