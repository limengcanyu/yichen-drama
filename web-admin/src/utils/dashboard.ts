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
