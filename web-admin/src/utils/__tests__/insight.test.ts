import { describe, expect, it } from 'vitest'
import {
  bizTypeLabel,
  diffStatus,
  diffTypeLabel,
  money,
  orderStatus,
  signedCoins,
} from '../insight'

describe('insight 文案与格式化', () => {
  it('订单状态三态文案与类型正确', () => {
    expect(orderStatus(0)).toEqual({ label: '待支付', type: 'warning' })
    expect(orderStatus(1)).toEqual({ label: '已支付', type: 'success' })
    expect(orderStatus(2)).toEqual({ label: '已关闭', type: 'info' })
  })

  it('订单状态未知码兜底不崩', () => {
    expect(orderStatus(9).label).toBe('未知(9)')
  })

  it('金币业务类型三种中文', () => {
    expect(bizTypeLabel('REGISTER_GIFT')).toBe('注册赠币')
    expect(bizTypeLabel('EPISODE_UNLOCK')).toBe('解锁单集')
    expect(bizTypeLabel('RECHARGE')).toBe('充值')
  })

  it('未知业务类型原样显示，空值给横杠', () => {
    expect(bizTypeLabel('NEW_THING')).toBe('NEW_THING')
    expect(bizTypeLabel()).toBe('-')
  })

  it('差异类型四类中文，后端给了 label 时以后端为准', () => {
    expect(diffTypeLabel('ORDER_WITHOUT_COIN')).toBe('订单已支付但未发币')
    expect(diffTypeLabel('BALANCE_MISMATCH')).toBe('账户余额与流水合计不一致')
    expect(diffTypeLabel('ORDER_WITHOUT_COIN', '后端文案')).toBe('后端文案')
  })

  it('差异状态三态与未知兜底', () => {
    expect(diffStatus(0).label).toBe('待处理')
    expect(diffStatus(1).label).toBe('已处理')
    expect(diffStatus(2).label).toBe('已忽略')
    expect(diffStatus(7).label).toBe('未知(7)')
  })

  it('金额分转元固定两位小数', () => {
    expect(money(1800)).toBe('¥18.00')
    expect(money(1)).toBe('¥0.01')
    expect(money(0)).toBe('¥0.00')
    expect(money(null)).toBe('-')
  })

  it('金币带正负号', () => {
    expect(signedCoins(1800)).toBe('+1800')
    expect(signedCoins(-30)).toBe('-30')
    expect(signedCoins(0)).toBe('0')
    expect(signedCoins(null)).toBe('-')
  })
})
