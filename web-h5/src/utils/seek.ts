/**
 * 进度条的比例换算独立成纯函数：
 * 页面里要把「指针位置」换成「媒体时间」，边界与异常值（时长为 0 / NaN）最容易出错，
 * 抽出来才能覆盖这些分支。
 */

/** 指针横坐标 → 0..1 比例，越界夹取 */
export function ratioFromClientX(rect: { left: number; width: number }, clientX: number): number {
  if (!rect.width || rect.width <= 0) return 0
  const raw = (clientX - rect.left) / rect.width
  if (!Number.isFinite(raw)) return 0
  return Math.min(1, Math.max(0, raw))
}

/** 比例 → 秒。时长非法时返回 0，绝不返回 NaN */
export function secondsFromRatio(ratio: number, duration: number): number {
  if (!Number.isFinite(duration) || duration <= 0) return 0
  if (!Number.isFinite(ratio)) return 0
  const clamped = Math.min(1, Math.max(0, ratio))
  return clamped * duration
}

/** 一步到位：指针横坐标 → 目标秒数 */
export function seekSeconds(
  rect: { left: number; width: number },
  clientX: number,
  duration: number
): number {
  return secondsFromRatio(ratioFromClientX(rect, clientX), duration)
}