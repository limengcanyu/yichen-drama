import { request } from './http'
import type {
  CoinFlow,
  PageResult,
  RechargeOrder,
  RechargePackage,
  WalletAccount,
  UnlockResult
} from './types'

export function fetchAccount(token: string | null): Promise<WalletAccount> {
  return request<WalletAccount>('/api/v1/wallet/account', { token })
}

export function fetchFlows(token: string | null, page = 1, size = 20): Promise<PageResult<CoinFlow>> {
  return request<PageResult<CoinFlow>>(`/api/v1/wallet/flows?page=${page}&size=${size}`, { token })
}

export function unlockEpisode(
  token: string | null,
  dramaId: number,
  episodeNo: number
): Promise<UnlockResult> {
  return request<UnlockResult>('/api/v1/wallet/unlock', {
    method: 'POST',
    token,
    body: { dramaId, episodeNo }
  })
}

export function fetchPackages(): Promise<RechargePackage[]> {
  return request<RechargePackage[]>('/api/v1/orders/packages')
}

export function createOrder(token: string | null, packageId: number): Promise<RechargeOrder> {
  return request<RechargeOrder>('/api/v1/orders', { method: 'POST', token, body: { packageId } })
}

export function fetchOrder(token: string | null, orderNo: string): Promise<RechargeOrder> {
  return request<RechargeOrder>(`/api/v1/orders/${orderNo}`, { token })
}

export function mockPay(token: string | null, orderNo: string): Promise<RechargeOrder> {
  return request<RechargeOrder>(`/api/v1/orders/${orderNo}/mock-pay`, { method: 'POST', token })
}
