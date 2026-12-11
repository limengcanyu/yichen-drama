import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '../api/http'

vi.mock('../api/auth', () => ({
  login: vi.fn(),
  refreshToken: vi.fn(),
  logout: vi.fn()
}))

const authApi = await import('../api/auth')
const { useAuthStore } = await import('./auth')

const USER = { id: 1, phone: '139****0001', nickname: '测试用户' }

function seedSession(access = 'access-old', refresh = 'refresh-old') {
  localStorage.setItem('yc.access', access)
  localStorage.setItem('yc.refresh', refresh)
  localStorage.setItem('yc.user', JSON.stringify(USER))
}

const unauthorized = () => new ApiError(20001, 401, '请先登录')

describe('auth store', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    vi.mocked(authApi.login).mockReset()
    vi.mocked(authApi.refreshToken).mockReset()
    vi.mocked(authApi.logout).mockReset()
  })

  it('登录后写入内存与 localStorage', async () => {
    vi.mocked(authApi.login).mockResolvedValue({
      accessToken: 'a1',
      refreshToken: 'r1',
      user: USER
    } as never)
    const auth = useAuthStore()

    await auth.login('13900001111', '123456')

    expect(auth.loggedIn).toBe(true)
    expect(auth.user).toEqual(USER)
    expect(localStorage.getItem('yc.access')).toBe('a1')
    expect(localStorage.getItem('yc.refresh')).toBe('r1')
    expect(JSON.parse(localStorage.getItem('yc.user')!)).toEqual(USER)
  })

  it('退出清空本地，即使后端撤销失败也算退出', async () => {
    seedSession()
    setActivePinia(createPinia())
    vi.mocked(authApi.logout).mockRejectedValue(new Error('网络挂了'))
    const auth = useAuthStore()

    await auth.logout()

    expect(auth.loggedIn).toBe(false)
    expect(auth.user).toBeNull()
    expect(localStorage.getItem('yc.access')).toBeNull()
    expect(localStorage.getItem('yc.refresh')).toBeNull()
  })

  it('401 时刷新一次并用新 token 重放', async () => {
    seedSession()
    setActivePinia(createPinia())
    vi.mocked(authApi.refreshToken).mockResolvedValue({
      accessToken: 'access-new',
      refreshToken: 'refresh-new',
      user: USER
    } as never)
    const auth = useAuthStore()

    const seen: Array<string | null> = []
    const result = await auth.withAuth(async (token) => {
      seen.push(token)
      if (token === 'access-old') throw unauthorized()
      return 'ok'
    })

    expect(result).toBe('ok')
    expect(seen).toEqual(['access-old', 'access-new'])
    expect(authApi.refreshToken).toHaveBeenCalledWith('refresh-old')
    expect(localStorage.getItem('yc.access')).toBe('access-new')
  })

  it('并发 401 只刷新一次（refresh 一次性轮换，不能互踩）', async () => {
    seedSession()
    setActivePinia(createPinia())
    let release: (value: unknown) => void = () => {}
    const pending = new Promise((resolve) => {
      release = resolve
    })
    vi.mocked(authApi.refreshToken).mockImplementation(() => pending as never)
    const auth = useAuthStore()

    const call = () =>
      auth.withAuth(async (token) => {
        if (token === 'access-old') throw unauthorized()
        return token
      })

    const both = Promise.all([call(), call()])
    await vi.waitFor(() => expect(authApi.refreshToken).toHaveBeenCalledTimes(1))
    release({ accessToken: 'access-new', refreshToken: 'refresh-new', user: USER })
    await both

    expect(authApi.refreshToken).toHaveBeenCalledTimes(1)
  })

  it('刷新失败就清空登录态并把错误抛给页面', async () => {
    seedSession()
    setActivePinia(createPinia())
    vi.mocked(authApi.refreshToken).mockRejectedValue(new ApiError(20002, 401, 'refresh 已失效'))
    const auth = useAuthStore()

    await expect(
      auth.withAuth(async () => {
        throw unauthorized()
      })
    ).rejects.toBeInstanceOf(ApiError)

    expect(auth.loggedIn).toBe(false)
    expect(localStorage.getItem('yc.access')).toBeNull()
  })

  it('非 401 的错误不刷新，直接抛', async () => {
    seedSession()
    setActivePinia(createPinia())
    const auth = useAuthStore()
    const error = new ApiError(30005, 403, '本集需解锁')

    await expect(
      auth.withAuth(async () => {
        throw error
      })
    ).rejects.toBe(error)
    expect(authApi.refreshToken).not.toHaveBeenCalled()
  })

  it('没有 refresh token 时不刷新（刷新也没用）', async () => {
    localStorage.setItem('yc.access', 'access-old')
    setActivePinia(createPinia())
    const auth = useAuthStore()

    await expect(
      auth.withAuth(async () => {
        throw unauthorized()
      })
    ).rejects.toBeInstanceOf(ApiError)
    expect(authApi.refreshToken).not.toHaveBeenCalled()
  })

  it('重放仍 401 时把错误抛出去，不无限重试', async () => {
    seedSession()
    setActivePinia(createPinia())
    vi.mocked(authApi.refreshToken).mockResolvedValue({
      accessToken: 'access-new',
      refreshToken: 'refresh-new',
      user: USER
    } as never)
    const auth = useAuthStore()

    await expect(
      auth.withAuth(async () => {
        throw unauthorized()
      })
    ).rejects.toBeInstanceOf(ApiError)
    expect(authApi.refreshToken).toHaveBeenCalledTimes(1)
  })
})