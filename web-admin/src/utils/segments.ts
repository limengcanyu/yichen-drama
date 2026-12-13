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

/** 分群 key → 中文名（P12-02 名单抽屉标题用），未知 key 原样返回。 */
const SEGMENT_LABELS: Record<string, string> = {
  free: '未付费',
  t1: '1–9.99 元',
  t2: '10–49.99 元',
  t3: '50–99.99 元',
  t4: '100 元+',
  silent: '沉默（没看也没充）',
  free_viewer: '只看不付',
  topup_idle: '充值未消费',
  light_payer: '轻度付费（1–2 集）',
  heavy_payer: '重度付费（3 集+）',
}

export function segmentLabel(key: string): string {
  return SEGMENT_LABELS[key] ?? key
}