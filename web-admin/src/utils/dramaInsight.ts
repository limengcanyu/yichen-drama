/** 单剧洞察的展示换算：纯函数，便于单测。 */

import type { EpisodeInsight } from '../api/types'

/** 到达率跌幅超过 20 个百分点就标出来，低于这个数属于正常波动。 */
export const DROP_ALERT = 0.2

/**
 * 相对上一集的到达率跌幅；首集或跌幅未达阈值返回 null。
 * 返回值是 0–1 的正数，展示时再过 percent()。
 */
export function dropFromPrev(current: EpisodeInsight, prev?: EpisodeInsight): number | null {
  if (!prev) return null
  const drop = prev.reachRate - current.reachRate
  // 1 - 0.8 在二进制里是 0.19999999999999996，比较时留一点容差
  if (drop < DROP_ALERT - 1e-9) return null
  return Number(drop.toFixed(3))
}

/** 条形宽度：clamp 到 0–100%，留两位小数避免抖动。 */
export function barWidth(rate: number): string {
  const clamped = Math.min(Math.max(rate, 0), 1)
  return `${(clamped * 100).toFixed(2)}%`
}

/** 分集标签：免费集给「免费」，付费集给「N 金币」。 */
export function episodeBadge(episode: EpisodeInsight): { text: string; type: 'success' | 'warning' } {
  if (episode.free) return { text: '免费', type: 'success' }
  return { text: `${episode.coinPrice} 金币`, type: 'warning' }
}
/**
 * 漏斗条宽度：以第一步人数为 100%。
 * 人数可能因上限截断而为 0（第一步就是 0），此时统一返回 0%，避免除零。
 */
export function funnelWidth(users: number, head: number): string {
  if (!Number.isFinite(users) || !Number.isFinite(head) || head <= 0) return '0%'
  const ratio = Math.max(0, Math.min(1, users / head))
  return `${(ratio * 100).toFixed(1)}%`
}
