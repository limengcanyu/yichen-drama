import { request } from './http'
import type { LoginResult, SmsCodeResult, UserInfo } from './types'

export function sendSmsCode(phone: string): Promise<SmsCodeResult> {
  return request<SmsCodeResult>('/api/v1/auth/sms-code', { method: 'POST', body: { phone } })
}

export function login(phone: string, code: string): Promise<LoginResult> {
  return request<LoginResult>('/api/v1/auth/login', { method: 'POST', body: { phone, code } })
}

export function refreshToken(token: string): Promise<LoginResult> {
  return request<LoginResult>('/api/v1/auth/refresh', {
    method: 'POST',
    body: { refreshToken: token }
  })
}

export function fetchMe(token: string): Promise<UserInfo> {
  return request<UserInfo>('/api/v1/user/me', { token })
}

export function logout(token: string): Promise<void> {
  return request<void>('/api/v1/auth/logout', { method: 'POST', token })
}
