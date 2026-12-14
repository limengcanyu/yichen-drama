/**
 * 专题效果页的纯计算：便于单测，不依赖组件与图表库。
 */

/** 漏斗条宽度：相对第一步，0 基给 0，永远落在 [0,100]%。 */
export function funnelWidth(value: number, base: number): string {
  if (!base || base <= 0 || !Number.isFinite(value) || value <= 0) return '0%'
  return `${Math.min(100, (value / base) * 100).toFixed(1)}%`
}

/** 成员条宽度：相对点击最多的那部剧，避免每行都按行内最大值拉满。 */
export function memberWidth(value: number, max: number): string {
  if (!max || max <= 0 || !Number.isFinite(value) || value <= 0) return '0%'
  return `${Math.min(100, (value / max) * 100).toFixed(1)}%`
}

/**
 * 没有任何采集痕迹：三个事件次数全 0。
 * 用来区分「还没接入埋点」与「接入了但没人看」——两者都显示 0，但话不一样。
 */
export function hasNoEvents(summary: { shows: number; views: number; clicks: number }): boolean {
  return summary.shows === 0 && summary.views === 0 && summary.clicks === 0
}

/** 四段漏斗的展示顺序与标签，曝光与进入按次数，播放按人数（交集），标签里写清楚。 */
export function funnelSteps(summary: {
  shows: number
  views: number
  clicks: number
  showUsers: number
  viewUsers: number
  clickUsers: number
  playUsers: number
}) {
  return [
    { key: 'shows', label: '专题曝光', value: summary.shows, users: summary.showUsers, unit: '次' },
    { key: 'views', label: '进入专题', value: summary.views, users: summary.viewUsers, unit: '次' },
    { key: 'clicks', label: '点击剧卡', value: summary.clicks, users: summary.clickUsers, unit: '次' },
    { key: 'play', label: '点过且看过', value: summary.playUsers, users: summary.playUsers, unit: '人' },
  ]
}