import { request } from './http'
import type { SmsCodeResult } from './types'

/** 注销前发码：服务端只发给当前登录账号绑定的手机号，前端不传号 */
export function requestDeleteCode(token: string | null): Promise<SmsCodeResult> {
  return request<SmsCodeResult>('/api/v1/user/delete-code', { method: 'POST', token })
}

/** confirm 必须是「注销账号」，服务端会再校验一次 */
export function deleteAccount(token: string | null, code: string, confirm: string): Promise<void> {
  return request<void>('/api/v1/user/delete', {
    method: 'POST',
    token,
    body: { code, confirm }
  })
}