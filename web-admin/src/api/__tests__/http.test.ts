import { beforeEach, describe, expect, it, vi } from 'vitest'

/** 拦截器里的 ElMessage 只是为了提示，测试里不需要真实实现 */
vi.mock('element-plus', () => ({ ElMessage: { error: vi.fn() } }))

import { request, TOKEN_KEY, USER_KEY } from '../http'

/** 造一个 axios 会reject 的适配器：模拟后端返回指定状态码 */
function failWith(status: number, code: number, message: string) {
  return () =>
    Promise.reject(
      Object.assign(new Error(`Request failed with status code ${status}`), {
        response: { status, data: { code, message } },
        config: { url: '/api/v1/admin/dramas' },
      }),
    )
}

/** 判断一个 promise 是否「永不结束」：给它一个 tick 的机会，仍未 settle 就算挂起 */
async function isPending(p: Promise<unknown>): Promise<boolean> {
  const marker = Symbol('pending')
  const winner = await Promise.race([p.then(() => marker, () => marker), Promise.resolve('still-pending')])
  return winner === 'still-pending'
}

describe('后台请求层：会话失效处理', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.resetModules()
  })

  it('401 时清掉令牌并把请求挂起，不产生未捕获的错误', async () => {
    localStorage.setItem(TOKEN_KEY, 'stale-token')
    localStorage.setItem(USER_KEY, JSON.stringify({ id: 1, role: 'super' }))

    const pending = request({ url: '/api/v1/admin/dramas', adapter: failWith(401, 20001, '请先登录') as never })

    // 拦截器是异步执行的，先给请求一个 tick，否则断言到的是「还没发出去」的状态
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(await isPending(pending)).toBe(true)
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
    expect(localStorage.getItem(USER_KEY)).toBeNull()
  })

  it('业务错误（如 409）仍然 reject 并带后端文案，页面可以自己处理', async () => {
    localStorage.setItem(TOKEN_KEY, 'ok-token')

    await expect(
      request({ url: '/api/v1/admin/dramas', adapter: failWith(409, 60006, '该剧有人解锁过，不能删除') as never }),
    ).rejects.toThrow('该剧有人解锁过，不能删除')
    // 非会话问题不应清掉登录态
    expect(localStorage.getItem(TOKEN_KEY)).toBe('ok-token')
  })
})