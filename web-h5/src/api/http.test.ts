import { afterEach, describe, expect, it, vi } from 'vitest'
import { ApiError, request } from './http'

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' }
  })
}

describe('request', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.useRealTimers()
  })

  it('解包 data 并带上 token', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse({ code: 0, data: { id: 1 } }))
    vi.stubGlobal('fetch', fetchMock)

    const data = await request<{ id: number }>('/api/v1/x', { token: 't1' })

    expect(data).toEqual({ id: 1 })
    const init = fetchMock.mock.calls[0][1] as RequestInit
    expect((init.headers as Record<string, string>).Authorization).toBe('Bearer t1')
  })

  it('业务错误码转成 ApiError 并保留 code', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(
      jsonResponse({ code: 20003, message: '验证码错误' }, 400)
    ))

    await expect(request('/api/v1/x')).rejects.toMatchObject({
      code: 20003,
      message: '验证码错误',
      httpStatus: 400
    })
  })

  it('非 JSON 响应报解析失败', async () => {
    // 每次返回新 Response：同一个 Response 的 body 只能读一次
    vi.stubGlobal('fetch', vi.fn().mockImplementation(() => Promise.resolve(
      new Response('<html>502</html>', { status: 502 })
    )))

    await expect(request('/api/v1/x')).rejects.toBeInstanceOf(ApiError)
    await expect(request('/api/v1/x')).rejects.toMatchObject({ httpStatus: 502 })
  })

  it('网络异常归一成「连接失败」', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))

    await expect(request('/api/v1/x')).rejects.toMatchObject({ code: -1, message: expect.stringContaining('网络连接失败') })
  })

  it('15 秒无响应抛超时，而不是一直转圈', async () => {
    vi.useFakeTimers()
    // 永不 resolve 的请求，模拟连接挂起
    vi.stubGlobal('fetch', vi.fn().mockImplementation((_path: string, init: RequestInit) =>
      new Promise((_resolve, reject) => {
        init.signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')))
      })
    ))

    const pending = request('/api/v1/x')
    const assertion = expect(pending).rejects.toMatchObject({ code: -1, message: expect.stringContaining('请求超时') })
    await vi.advanceTimersByTimeAsync(15_000)
    await assertion
  })

  it('调用方取消时保持 AbortError，不误报成超时', async () => {
    vi.stubGlobal('fetch', vi.fn().mockImplementation((_path: string, init: RequestInit) =>
      new Promise((_resolve, reject) => {
        init.signal?.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')))
      })
    ))
    const outer = new AbortController()

    const pending = request('/api/v1/x', { signal: outer.signal })
    outer.abort()

    await expect(pending).rejects.toMatchObject({ name: 'AbortError' })
  })
})