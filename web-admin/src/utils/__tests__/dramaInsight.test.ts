import { describe, expect, it } from 'vitest'
import type { EpisodeInsight } from '../../api/types'
import { barWidth, DROP_ALERT, dropFromPrev, episodeBadge } from '../dramaInsight'

function ep(no: number, reachRate: number, extra: Partial<EpisodeInsight> = {}): EpisodeInsight {
  return {
    no,
    episodeId: 100 + no,
    free: no === 1,
    coinPrice: no === 1 ? 0 : 30,
    plays: 10,
    users: Math.round(reachRate * 10),
    finishes: 3,
    finishRate: 0.3,
    avgProgress: 0.5,
    unlocks: 0,
    reachRate,
    ...extra,
  }
}

describe('dramaInsight 展示换算', () => {
  it('首集没有跌幅', () => {
    expect(dropFromPrev(ep(1, 1))).toBeNull()
  })

  it('跌幅达到阈值才标出来', () => {
    expect(dropFromPrev(ep(2, 0.8), ep(1, 1))).toBeCloseTo(DROP_ALERT, 5)
    expect(dropFromPrev(ep(2, 0.85), ep(1, 1))).toBeNull()
  })

  it('到达率回升不产生负数', () => {
    expect(dropFromPrev(ep(2, 1), ep(1, 0.6))).toBeNull()
  })

  it('跌幅保留三位小数，避免浮点尾巴', () => {
    expect(dropFromPrev(ep(3, 0.3333), ep(2, 0.6667))).toBe(0.333)
  })

  it('条形宽度夹在 0–100%', () => {
    expect(barWidth(1)).toBe('100.00%')
    expect(barWidth(0.756)).toBe('75.60%')
    expect(barWidth(0)).toBe('0.00%')
    expect(barWidth(-0.2)).toBe('0.00%')
    expect(barWidth(1.4)).toBe('100.00%')
  })

  it('免费集与付费集的标签', () => {
    expect(episodeBadge(ep(1, 1))).toEqual({ text: '免费', type: 'success' })
    expect(episodeBadge(ep(2, 0.5))).toEqual({ text: '30 金币', type: 'warning' })
  })
})