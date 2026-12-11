import { computed, ref } from 'vue'
import { ApiError } from '../api/http'
import type { RechargeOrder, RechargePackage } from '../api/types'

export interface RechargeDeps {
  /** 套餐只从后端拿，前端不维护价格表 */
  loadPackages: () => Promise<RechargePackage[]>
  createOrder: (packageId: number) => Promise<RechargeOrder>
  /** 调起支付；Mock 渠道下就是打 mock-pay */
  payOrder: (orderNo: string) => Promise<RechargeOrder>
  /** 到账成功：页面刷新余额与流水 */
  onPaid: (order: RechargeOrder) => void
  /** 未登录：跳登录，不在这里发请求 */
  onLogin: () => void
}

function messageOf(error: unknown, fallback: string): string {
  const message = (error as { message?: unknown } | null)?.message
  return typeof message === 'string' && message.trim() ? message : fallback
}

function isUnauthorized(error: unknown): boolean {
  return error instanceof ApiError && (error.httpStatus === 401 || error.code === 20001)
}

/**
 * 充值弹层：打开拉套餐 → 选档 → 下单 → 支付 → 成功后回调刷新余额。
 * 支付成功与否只看订单状态，不本地加钱；Mock 关闭时订单回 mockPay=false，如实提示渠道未接入。
 */
export function useRecharge(deps: RechargeDeps) {
  const open = ref(false)
  const loading = ref(false)
  const paying = ref(false)
  const hint = ref('')
  const packages = ref<RechargePackage[]>([])
  const selectedId = ref<number | null>(null)

  const selected = computed(
    () => packages.value.find((item) => item.id === selectedId.value) ?? null
  )

  async function openSheet() {
    open.value = true
    hint.value = ''
    if (packages.value.length) {
      if (selectedId.value === null) selectedId.value = packages.value[0].id
      return
    }
    loading.value = true
    try {
      const list = await deps.loadPackages()
      packages.value = list
      selectedId.value = list.length ? list[0].id : null
    } catch (error) {
      hint.value = messageOf(error, '套餐加载失败，请重试')
    } finally {
      loading.value = false
    }
  }

  function closeSheet() {
    if (paying.value) return
    open.value = false
    hint.value = ''
  }

  function select(id: number) {
    if (paying.value) return
    selectedId.value = id
    hint.value = ''
  }

  /** 返回 true 表示已到账 */
  async function pay(): Promise<boolean> {
    if (paying.value || !selected.value) return false
    paying.value = true
    hint.value = ''
    try {
      const order = await deps.createOrder(selected.value.id)
      if (!order.mockPay) {
        hint.value = '支付渠道接入中，请稍后再试'
        return false
      }
      const paid = await deps.payOrder(order.orderNo)
      open.value = false
      deps.onPaid(paid)
      return true
    } catch (error) {
      if (isUnauthorized(error)) {
        open.value = false
        deps.onLogin()
        return false
      }
      hint.value = messageOf(error, '支付失败，请重试')
      return false
    } finally {
      paying.value = false
    }
  }

  return { open, loading, paying, hint, packages, selectedId, selected, openSheet, closeSheet, select, pay }
}