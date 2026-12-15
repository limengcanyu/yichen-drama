import { defineStore } from 'pinia'
import { fetchMe, login as loginApi } from '../api/admin'
import { TOKEN_KEY, USER_KEY } from '../api/http'
import type { AdminUser } from '../api/types'

function readUser(): AdminUser | null {
  const raw = localStorage.getItem(USER_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw) as AdminUser
  } catch {
    return null
  }
}

export const useAdminAuthStore = defineStore('adminAuth', {
  state: () => ({
    token: localStorage.getItem(TOKEN_KEY) ?? '',
    user: readUser(),
  }),
  getters: {
    loggedIn: (state) => Boolean(state.token),
  },
  actions: {
    async login(username: string, password: string) {
      const result = await loginApi(username, password)
      this.token = result.token
      localStorage.setItem(TOKEN_KEY, result.token)
      // 登录响应没有 id/username，补一次 me 拿全，同时验证令牌可用；失败则回滚，不留半截登录态
      try {
        const me = await fetchMe()
        this.user = {
          id: me.id,
          username: me.username,
          displayName: me.displayName,
          role: me.role,
          capabilities: me.capabilities ?? [],
        }
        localStorage.setItem(USER_KEY, JSON.stringify(this.user))
      } catch (e) {
        this.logout()
        throw e
      }
    },
    /** 刷新页面后用本地令牌回查一次身份；账号被删/停用或库被重置时清掉残留登录态。 */
    async restore() {
      if (!this.token) return
      const me = await fetchMe()
      this.user = {
        id: me.id,
        username: me.username,
        displayName: me.displayName,
        role: me.role,
        capabilities: me.capabilities ?? [],
      }
      localStorage.setItem(USER_KEY, JSON.stringify(this.user))
    },
    logout() {
      this.token = ''
      this.user = null
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
    },
  },
})