import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import * as authApi from '../api/auth'
import { ApiError } from '../api/http'
import type { UserInfo } from '../api/types'

const KEY_ACCESS = 'yc.access'
const KEY_REFRESH = 'yc.refresh'
const KEY_USER = 'yc.user'

function readUser(): UserInfo | null {
  const raw = localStorage.getItem(KEY_USER)
  if (!raw) return null
  try {
    return JSON.parse(raw) as UserInfo
  } catch {
    return null
  }
}

/**
 * 登录态。refresh 是一次性轮换的，多个请求同时 401 会互踩，
 * 所以刷新用单例 Promise 串行化，后来者复用同一个结果。
 */
export const useAuthStore = defineStore('auth', () => {
  const accessToken = ref<string | null>(localStorage.getItem(KEY_ACCESS))
  const refreshTokenValue = ref<string | null>(localStorage.getItem(KEY_REFRESH))
  const user = ref<UserInfo | null>(readUser())
  const loggedIn = computed(() => !!accessToken.value)

  function persist() {
    setOrRemove(KEY_ACCESS, accessToken.value)
    setOrRemove(KEY_REFRESH, refreshTokenValue.value)
    setOrRemove(KEY_USER, user.value ? JSON.stringify(user.value) : null)
  }

  function setOrRemove(key: string, value: string | null) {
    if (value === null) localStorage.removeItem(key)
    else localStorage.setItem(key, value)
  }

  function apply(result: { accessToken: string; refreshToken: string; user: UserInfo }) {
    accessToken.value = result.accessToken
    refreshTokenValue.value = result.refreshToken
    user.value = result.user
    persist()
  }

  async function login(phone: string, code: string) {
    apply(await authApi.login(phone, code))
  }

  async function logout() {
    const token = accessToken.value
    clear()
    if (token) {
      // 后端撤销失败不影响本地退出
      await authApi.logout(token).catch(() => undefined)
    }
  }

  function clear() {
    accessToken.value = null
    refreshTokenValue.value = null
    user.value = null
    persist()
  }

  let refreshing: Promise<void> | null = null

  async function refreshOnce(): Promise<void> {
    if (!refreshing) {
      refreshing = (async () => {
        const current = refreshTokenValue.value
        if (!current) throw new ApiError(20001, 401, '未登录')
        try {
          apply(await authApi.refreshToken(current))
        } catch (e) {
          clear()
          throw e
        }
      })().finally(() => {
        refreshing = null
      })
    }
    return refreshing
  }

  /** 带身份请求：401 时刷新一次再重试一次；仍失败就抛给页面处理。 */
  async function withAuth<T>(call: (token: string | null) => Promise<T>): Promise<T> {
    try {
      return await call(accessToken.value)
    } catch (e) {
      const canRetry = e instanceof ApiError && e.httpStatus === 401 && !!refreshTokenValue.value
      if (!canRetry) throw e
      await refreshOnce()
      return await call(accessToken.value)
    }
  }

  return { accessToken, user, loggedIn, login, logout, clear, withAuth }
})
