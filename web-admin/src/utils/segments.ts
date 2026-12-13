/**
 * 用户分群的展示格式化（P10-03）。后端一律给「分」，这里才转成元，
 * 免得金额在传输层出现 12.000000000000002。
 */

/** 分 → 元。0 与非法值统一给「¥0」；上万元用「万元」缩写，避免表格里一列数字太宽。 */
export function formatYuan(cents: number): string {
  if (!Number.isFinite(cents) || cents <= 0) return '¥0'
  const yuan = cents / 100
  if (yuan >= 10000) return `${(yuan / 10000).toFixed(1)} 万元`
  return `¥${yuan.toFixed(2)}`
}

/** 人均解锁集数：保留两位，但整数不补 .00，读起来更像「集」而不是金额。 */
export function formatUnlocks(value: number): string {
  if (!Number.isFinite(value) || value <= 0) return '0'
  return Number.isInteger(value) ? String(value) : value.toFixed(2)
}

/** 时间口径文案：0 表示全站累计（P12-01），其余为「近 N 天」。 */
export function windowLabel(days: number): string {
  return Number.isFinite(days) && days > 0 ? `近 ${days} 天` : '全站累计'
}