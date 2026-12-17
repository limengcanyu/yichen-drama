import { api } from './api'
import { ADMIN_PASSWORD, ADMIN_USER, VIEWER_PHONE } from './env'

export interface AdminSession {
  token: string
  id: number
  username: string
  role: string
  capabilities: string[]
}

/** 超管登录：走接口，后台登录 UI 的细节由 capability 用例验一次就够 */
export async function adminLogin(): Promise<AdminSession> {
  const data = await api<{ token: string; id: number; username: string; role: string; capabilities: string[] }>(
    'POST',
    '/api/v1/admin/auth/login',
    { body: { username: ADMIN_USER, password: ADMIN_PASSWORD } }
  )
  return data
}

/** 建一个运营账号，返回它的登录信息。用户名带时间戳，避免和上一次残留撞唯一键 */
export async function createOperator(
  superToken: string,
  suffix: string
): Promise<{ id: number; username: string; password: string }> {
  const username = `e2e_ops_${suffix}`
  const password = 'e2e-ops-pass-2026'
  const created = await api<{ id: number }>('POST', '/api/v1/admin/admins', {
    token: superToken,
    body: { username, displayName: 'E2E 运营', role: 'OPERATOR', password },
  })
  return { id: created.id, username, password }
}

/** 停用一个后台账号（清理用） */
export async function disableAdmin(token: string, id: number): Promise<void> {
  await api('PUT', `/api/v1/admin/admins/${id}/status`, { token, body: { status: 0 } })
}

/** 观众端：拿 debugCode 再换 token。Mock 短信通道会把验证码放在响应里（见 docs/09） */
export async function viewerLogin(phone = VIEWER_PHONE): Promise<{ token: string; userId: number }> {
  const sent = await api<{ debugCode?: string }>('POST', '/api/v1/auth/sms-code', { body: { phone } })
  if (!sent.debugCode) {
    throw new Error('Mock 短信通道没有返回 debugCode：确认后端以 local/开发 profile 启动（YC_SMS_MOCK=true）')
  }
  const logged = await api<{ accessToken: string; user: { id: number } }>('POST', '/api/v1/auth/login', {
    body: { phone, code: sent.debugCode },
  })
  return { token: logged.accessToken, userId: logged.user.id }
}

export interface WalletAccount {
  balance: number
}

export async function viewerBalance(token: string): Promise<number> {
  const account = await api<WalletAccount>('GET', '/api/v1/wallet/account', { token })
  return account.balance
}

/**
 * 余额保底：解锁用例要花金币，而同一个手机号只能领一次新人 60 金币。
 * 余额不够就按最小套餐充一次（Mock 渠道下单即成功，不会真扣钱）。
 */
export async function ensureBalance(token: string, atLeast: number): Promise<number> {
  const current = await viewerBalance(token)
  if (current >= atLeast) return current
  const packages = await api<Array<{ id: number; coins: number }>>('GET', '/api/v1/orders/packages')
  const picked = packages
    .slice()
    .sort((a, b) => a.coins - b.coins)
    .find((p) => current + p.coins >= atLeast)
  if (!picked) throw new Error(`没有能补到 ${atLeast} 金币的充值套餐`)
  const order = await api<{ orderNo: string }>('POST', '/api/v1/orders', {
    token,
    body: { packageId: picked.id },
  })
  await api('POST', `/api/v1/orders/${order.orderNo}/mock-pay`, { token })
  return viewerBalance(token)
}