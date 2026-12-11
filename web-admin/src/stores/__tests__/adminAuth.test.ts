import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const loginApi = vi.fn()
const fetchMe = vi.fn()

vi.mock('../../api/admin', () => ({
  login: (...args: unknown[]) => loginApi(...args),
  fetchMe: () => fetchMe()
}))

const { useAdminAuthStore } = await import('../adminAuth')
const { TOKEN_KEY, USER_KEY } = await import('../../api/http')

describe('adminAuth store', () => {
  beforeEach(() => {
    localStorage.clear()
    loginApi.mockReset()
    fetchMe.mockReset()
    setActivePinia(createPinia())
  })

  it('未登录时 loggedIn 为 false', () => {
    const store = useAdminAuthStore()
    expect(store.loggedIn).toBe(false)
    expect(store.user).toBeNull()
  })

  it('登录写 token 并补 me', async () => {
    loginApi.mockResolvedValue({ token: 't1' })
    fetchMe.mockResolvedValue({ id: 1, username: 'admin', displayName: '超级管理员', role: 'SUPER_ADMIN' })

    const store = useAdminAuthStore()
    await store.login('admin', 'pwd')

    expect(store.token).toBe('t1')
    expect(store.user?.displayName).toBe('超级管理员')
    expect(localStorage.getItem(TOKEN_KEY)).toBe('t1')
    expect(JSON.parse(localStorage.getItem(USER_KEY) ?? '{}').role).toBe('SUPER_ADMIN')
    expect(store.loggedIn).toBe(true)
  })

  it('登录后 me 失败则回滚登录态', async () => {
    loginApi.mockResolvedValue({ token: 't1' })
    fetchMe.mockRejectedValue(new Error('me 挂了'))

    const store = useAdminAuthStore()
    await expect(store.login('admin', 'pwd')).rejects.toThrow('me 挂了')
    expect(store.token).toBe('')
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
    expect(localStorage.getItem(USER_KEY)).toBeNull()
  })

  it('logout 清空内存与本地', () => {
    localStorage.setItem(TOKEN_KEY, 't1')
    localStorage.setItem(USER_KEY, JSON.stringify({ id: 1, username: 'admin' }))
    const store = useAdminAuthStore()
    store.logout()
    expect(store.token).toBe('')
    expect(store.user).toBeNull()
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
    expect(localStorage.getItem(USER_KEY)).toBeNull()
  })
})
