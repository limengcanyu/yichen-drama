/** 看板用的换算与坐标计算：纯函数，便于单测，不依赖图表库。 */

/** 0–1 的比率转百分比，保留一位小数；0 显示 0%。 */
export function percent(rate?: number | null): string {
  if (rate == null || Number.isNaN(rate)) return '0%'
  const value = rate * 100
  if (value === 0) return '0%'
  return `${value.toFixed(1).replace(/\.0$/, '')}%`
}

/** 金额：分转元并加千分位。 */
export function kpiMoney(cents?: number | null): string {
  const yuan = (cents ?? 0) / 100
  return `¥${yuan.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`
}

/**
 * 日期轴标签：MM-DD，最后一天显示「今天」。
 * 天数多时按步长抽稀（只保留头和每 step 天），避免 30 天时标签挤成一片。
 */
export function axisLabels(dates: string[], maxLabels = 7): string[] {
  if (!dates.length) return []
  const step = Math.max(1, Math.ceil((dates.length - 1) / Math.max(1, maxLabels - 1)))
  return dates.map((date, index) => {
    if (index === dates.length - 1) return '今天'
    if (index % step !== 0) return ''
    const parts = date.split('-')
    return parts.length === 3 ? `${parts[1]}-${parts[2]}` : date
  })
}

/**
 * 折线坐标串。空数组给空串；全 0 或单点都给一条水平/居中线，绝不产生 NaN。
 * 宽高为绘图区尺寸，点均匀分布。
 */
export function linePoints(values: number[], width: number, height: number): string {
  if (!values.length || width <= 0 || height <= 0) return ''
  const max = Math.max(...values, 0)
  if (values.length === 1) {
    // 单点画不出线，给一个居中的点；值为 0 时贴底，避免除零
    const y = max === 0 ? height : height - (Math.max(values[0], 0) / max) * height
    return `${(width / 2).toFixed(1)},${y.toFixed(1)}`
  }
  if (max === 0) {
    return `0.0,${height.toFixed(1)} ${width.toFixed(1)},${height.toFixed(1)}`
  }
  const step = width / (values.length - 1)
  return values
    .map((value, index) => {
      const x = step * index
      const y = height - (Math.max(value, 0) / max) * height
      return `${x.toFixed(1)},${y.toFixed(1)}`
    })
    .join(' ')
}

export interface ChartPoint {
  x: number
  y: number
}

/**
 * 折线各点坐标，给悬停定位用。与 linePoints 同一套缩放规则：
 * 单点居中、全 0 贴底，坐标永远落在 [0,width]×[0,height] 内。
 */
export function chartPoints(values: number[], width: number, height: number): ChartPoint[] {
  if (!values.length || width <= 0 || height <= 0) return []
  const max = Math.max(...values, 0)
  const yOf = (value: number) => (max === 0 ? height : height - (Math.max(value, 0) / max) * height)
  if (values.length === 1) return [{ x: width / 2, y: yOf(values[0]) }]
  const step = width / (values.length - 1)
  return values.map((value, index) => ({ x: step * index, y: yOf(value) }))
}

const clampY = (y: number, height: number) => Math.min(height, Math.max(0, y))

/**
 * 平滑折线路径（Catmull-Rom 转三次贝塞尔）。
 * 控制点系数 0.18 比默认 1/6 更收，避免相邻点忽高忽低时曲线甩出画布；
 * 控制点的 y 再夹到 [0,height]，宁可略平也不越界。
 */
export function smoothPath(values: number[], width: number, height: number): string {
  const pts = chartPoints(values, width, height)
  if (!pts.length) return ''
  if (pts.length === 1) return `M ${pts[0].x.toFixed(1)} ${pts[0].y.toFixed(1)}`
  const flat = values.every((v) => v <= 0)
  if (flat) return `M 0 ${height.toFixed(1)} L ${width.toFixed(1)} ${height.toFixed(1)}`
  const t = 0.18
  let d = `M ${pts[0].x.toFixed(1)} ${pts[0].y.toFixed(1)}`
  for (let i = 0; i < pts.length - 1; i++) {
    const p0 = pts[i - 1] ?? pts[i]
    const p1 = pts[i]
    const p2 = pts[i + 1]
    const p3 = pts[i + 2] ?? p2
    const c1x = p1.x + (p2.x - p0.x) * t
    const c1y = clampY(p1.y + (p2.y - p0.y) * t, height)
    const c2x = p2.x - (p3.x - p1.x) * t
    const c2y = clampY(p2.y - (p3.y - p1.y) * t, height)
    d += ` C ${c1x.toFixed(1)} ${c1y.toFixed(1)} ${c2x.toFixed(1)} ${c2y.toFixed(1)} ${p2.x.toFixed(1)} ${p2.y.toFixed(1)}`
  }
  return d
}

/** 轴刻度上限：给一个「好看」的整数，避免刻度出现 37 这种数。 */
export function niceMax(values: number[]): number {
  const max = Math.max(...values, 0)
  if (max <= 0) return 1
  const magnitude = Math.pow(10, Math.floor(Math.log10(max)))
  for (const factor of [1, 1.5, 2, 3, 5, 10]) {
    const candidate = factor * magnitude
    if (candidate >= max) return candidate
  }
  return 10 * magnitude
}
