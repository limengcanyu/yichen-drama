/** 订单 / 流水 / 对账三页共用的文案与格式化，集中一处便于对口径。 */

export interface Labeled {
  label: string
  type: 'info' | 'success' | 'warning' | 'danger' | 'primary'
}

const ORDER_STATUS: Record<number, Labeled> = {
  0: { label: '待支付', type: 'warning' },
  1: { label: '已支付', type: 'success' },
  2: { label: '已关闭', type: 'info' },
}

export function orderStatus(status: number): Labeled {
  return ORDER_STATUS[status] ?? { label: `未知(${status})`, type: 'info' }
}

const BIZ_TYPE: Record<string, string> = {
  REGISTER_GIFT: '注册赠币',
  EPISODE_UNLOCK: '解锁单集',
  RECHARGE: '充值',
}

export function bizTypeLabel(bizType?: string): string {
  if (!bizType) return '-'
  return BIZ_TYPE[bizType] ?? bizType
}

const DIFF_TYPE: Record<string, string> = {
  ORDER_WITHOUT_COIN: '订单已支付但未发币',
  COIN_WITHOUT_ORDER: '充值流水找不到已支付订单',
  AMOUNT_MISMATCH: '订单金币与流水金额不一致',
  BALANCE_MISMATCH: '账户余额与流水合计不一致',
}

export function diffTypeLabel(diffType?: string, fallback?: string): string {
  if (fallback) return fallback
  if (!diffType) return '-'
  return DIFF_TYPE[diffType] ?? diffType
}

const DIFF_STATUS: Record<number, Labeled> = {
  0: { label: '待处理', type: 'danger' },
  1: { label: '已处理', type: 'success' },
  2: { label: '已忽略', type: 'info' },
}

export function diffStatus(status: number): Labeled {
  return DIFF_STATUS[status] ?? { label: `未知(${status})`, type: 'info' }
}

/** 分转元，固定两位小数。 */
export function money(cents?: number | null): string {
  if (cents == null) return '-'
  return `¥${(cents / 100).toFixed(2)}`
}

/** 金币带正负号，0 不带号。 */
export function signedCoins(amount?: number | null): string {
  if (amount == null) return '-'
  return amount > 0 ? `+${amount}` : String(amount)
}
