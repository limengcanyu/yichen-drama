/** 播放明细筛选的日期口径：默认近 7 天、跨度上限 92 天（与后端 PlayLogQueryRules 一致）。 */

export const MAX_RANGE_DAYS = 92
export const DEFAULT_RECENT_DAYS = 7

export type DateRange = [string, string] | []

function pad(n: number) {
  return String(n).padStart(2, '0')
}

/** 本地日期字符串 yyyy-MM-dd，不经过 UTC，避免时区把日期推错一天。 */
export function dateStr(date: Date): string {
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export function todayStr(now = new Date()): string {
  return dateStr(now)
}

/** 近 N 天（含今天）：[今天-(N-1), 今天]。 */
export function recentRange(days = DEFAULT_RECENT_DAYS, now = new Date()): [string, string] {
  const end = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  const start = new Date(end)
  start.setDate(start.getDate() - (days - 1))
  return [dateStr(start), dateStr(end)]
}

/** 含首尾的天数。 */
export function rangeDays(range: DateRange): number {
  if (range.length !== 2) return 0
  const [from, to] = range
  const start = new Date(`${from}T00:00:00`)
  const end = new Date(`${to}T00:00:00`)
  return Math.round((end.getTime() - start.getTime()) / 86400000) + 1
}

/** 把晚于今天的日期夹到今天：手动输入也不至于查出个空结果。 */
export function clampRange(range: DateRange, now = new Date()): DateRange {
  if (range.length !== 2) return range
  const today = todayStr(now)
  const from = range[0] > today ? today : range[0]
  const to = range[1] > today ? today : range[1]
  return [from, to]
}

/** 返回错误文案，合法返回 null。空范围按「未选择」处理，由调用方决定是否必填。 */
export function validateRange(range: DateRange): string | null {
  if (range.length !== 2) return '请选择日期范围'
  const [from, to] = range
  if (from > to) return '开始日期不能晚于结束日期'
  if (rangeDays(range) > MAX_RANGE_DAYS) return `日期跨度不能超过 ${MAX_RANGE_DAYS} 天`
  return null
}

export interface PlayLogFilter {
  dramaId?: number
  uid?: number
  finished?: number
  range: DateRange
  page?: number
  size?: number
}

/** 只带有效参数：空值不发，避免后端把 undefined 当筛选条件。 */
export function toQuery(filter: PlayLogFilter): Record<string, string | number> {
  const params: Record<string, string | number> = {}
  if (filter.dramaId) params.dramaId = filter.dramaId
  if (filter.uid) params.uid = filter.uid
  if (filter.finished === 0 || filter.finished === 1) params.finished = filter.finished
  if (filter.range.length === 2) {
    params.dateFrom = filter.range[0]
    params.dateTo = filter.range[1]
  }
  if (filter.page) params.page = filter.page
  if (filter.size) params.size = filter.size
  return params
}

/** 秒 → mm:ss，用于播放位置列。 */
export function secLabel(sec: number): string {
  const safe = Math.max(0, Math.floor(sec || 0))
  return `${pad(Math.floor(safe / 60))}:${pad(safe % 60)}`
}