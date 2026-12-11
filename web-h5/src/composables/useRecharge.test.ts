import { describe, expect, it, vi } from 'vitest'
import { useRecharge } from './useRecharge'
import { ApiError } from '../api/http'
import type { RechargeOrder, RechargePackage } from '../api/types'

const PACKAGES: RechargePackage[] = [
  { id: 1, coins: 600, amountCents: 600, label: '600 金币' },
  { id: 2, coins: 1800, amountCents: 1800, label: '1800 金币' },
  { id: 3, coins: 3000, amountCents: 3000, label: '3000 金币' }
]

function order(overrides: Partial<RechargeOrder> = {}): RechargeOrder {
  return {
    orderNo: 'YC20261211120000000001',
    packageId: 1,
    coins: 600,
    amountCents: 600,
    channel: 'MOCK',
    status: 0,
    mockPay: true,
    createdAt: 1796958028400,
    ...overrides
  }
}

function setup(opts: {
  loadPackages?: () => Promise<RechargePackage[]>
  createOrder?: (packageId: number) => Promise<RechargeOrder>
  payOrder?: (orderNo: string) => Promise<RechargeOrder>
} = {}) {
  const loadPackages = vi.fn(opts.loadPackages ?? (async () => PACKAGES))
  const createOrder = vi.fn(opts.createOrder ?? (async (packageId: number) =>
    order({ packageId, coins: PACKAGES[packageId - 1].coins })
  ))
  const payOrder = vi.fn(opts.payOrder ?? (async (orderNo: string) =>
    order({ orderNo, status: 1, mockPay: false })
  ))
  const onPaid = vi.fn()
  const onLogin = vi.fn()
  const state = useRecharge({ loadPackages, createOrder, payOrder, onPaid, onLogin })
  return { state, loadPackages, createOrder, payOrder, onPaid, onLogin }
}

describe('useRecharge', () => {
  it('打开弹层拉套餐，默认选中第一档', async () => {
    const { state, loadPackages } = setup()

    await state.openSheet()

    expect(state.open.value).toBe(true)
    expect(loadPackages).toHaveBeenCalledTimes(1)
    expect(state.selected.value?.id).toBe(1)
    expect(state.loading.value).toBe(false)
  })

  it('套餐只拉一次，再次打开直接复用', async () => {
    const { state, loadPackages } = setup()

    await state.openSheet()
    state.closeSheet()
    await state.openSheet()

    expect(loadPackages).toHaveBeenCalledTimes(1)
    expect(state.open.value).toBe(true)
  })

  it('拉套餐失败：提示后端文案，弹层留着可重试', async () => {
    const { state } = setup({
      loadPackages: async () => {
        throw new Error('服务开小差了')
      }
    })

    await state.openSheet()

    expect(state.open.value).toBe(true)
    expect(state.hint.value).toBe('服务开小差了')
    expect(state.selected.value).toBeNull()
  })

  it('切换套餐后按钮金额跟着变', async () => {
    const { state } = setup()
    await state.openSheet()

    state.select(3)

    expect(state.selectedId.value).toBe(3)
    expect(state.selected.value?.amountCents).toBe(3000)
    expect(state.selected.value?.coins).toBe(3000)
  })

  it('支付成功：先下单再支付，关闭弹层并回调一次', async () => {
    const { state, createOrder, payOrder, onPaid } = setup()
    await state.openSheet()
    state.select(2)

    const ok = await state.pay()

    expect(ok).toBe(true)
    expect(createOrder).toHaveBeenCalledWith(2)
    expect(payOrder).toHaveBeenCalledWith('YC20261211120000000001')
    expect(onPaid).toHaveBeenCalledTimes(1)
    expect(onPaid.mock.calls[0][0].status).toBe(1)
    expect(state.open.value).toBe(false)
    expect(state.paying.value).toBe(false)
  })

  it('Mock 关闭时不伪造成功：提示渠道接入中，不调支付', async () => {
    const { state, payOrder, onPaid } = setup({
      createOrder: async () => order({ mockPay: false })
    })
    await state.openSheet()

    const ok = await state.pay()

    expect(ok).toBe(false)
    expect(payOrder).not.toHaveBeenCalled()
    expect(onPaid).not.toHaveBeenCalled()
    expect(state.hint.value).toContain('支付渠道接入中')
    expect(state.open.value).toBe(true)
  })

  it('下单失败透传文案，弹层保留可重试', async () => {
    const { state, onPaid } = setup({
      createOrder: async () => {
        throw new Error('订单金额不一致')
      }
    })
    await state.openSheet()

    const ok = await state.pay()

    expect(ok).toBe(false)
    expect(state.hint.value).toBe('订单金额不一致')
    expect(onPaid).not.toHaveBeenCalled()
    expect(state.open.value).toBe(true)
    expect(state.paying.value).toBe(false)
  })

  it('连点支付只走一次链路', async () => {
    let release: (value: RechargeOrder) => void = () => {}
    const { state, createOrder } = setup({
      createOrder: () =>
        new Promise<RechargeOrder>((resolve) => {
          release = resolve
        })
    })
    await state.openSheet()

    const first = state.pay()
    const second = state.pay()

    await expect(second).resolves.toBe(false)
    release(order())
    await expect(first).resolves.toBe(true)
    expect(createOrder).toHaveBeenCalledTimes(1)
  })

  it('支付中不允许关闭弹层', async () => {
    const { state } = setup({
      createOrder: () => new Promise<RechargeOrder>(() => {})
    })
    await state.openSheet()
    void state.pay()

    state.closeSheet()

    expect(state.open.value).toBe(true)
  })

  it('401 跳登录、不报错', async () => {
    const { state, onLogin } = setup({
      createOrder: async () => {
        throw new ApiError(20001, 401, '未登录')
      }
    })
    await state.openSheet()

    const ok = await state.pay()

    expect(ok).toBe(false)
    expect(onLogin).toHaveBeenCalledTimes(1)
    expect(state.hint.value).toBe('')
  })
})