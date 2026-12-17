import { API } from './env'

/**
 * 直接打后端接口的轻量客户端。E2E 用它做「预置与清理」——造账号、补余额、删测试数据，
 * 这些动作不是被测对象，走 UI 只是把用例变慢、变脆。
 *
 * 统一响应体是 `{code, message, data}`，HTTP 状态码才是成败依据（见 docs/05）。
 */
export async function api<T = unknown>(
  method: 'GET' | 'POST' | 'PUT' | 'DELETE',
  path: string,
  opts: { token?: string; body?: unknown; expect?: number } = {}
): Promise<T> {
  const headers: Record<string, string> = { Accept: 'application/json' }
  if (opts.body !== undefined) headers['Content-Type'] = 'application/json'
  if (opts.token) headers.Authorization = `Bearer ${opts.token}`

  const res = await fetch(`${API}${path}`, {
    method,
    headers,
    body: opts.body === undefined ? undefined : JSON.stringify(opts.body),
  })
  const text = await res.text()
  let json: { code?: number; message?: string; data?: T } | undefined
  try {
    json = text ? JSON.parse(text) : undefined
  } catch {
    throw new Error(`${method} ${path} 返回的不是 JSON（HTTP ${res.status}）：${text.slice(0, 200)}`)
  }
  const expect = opts.expect ?? 200
  if (res.status !== expect) {
    throw new Error(
      `${method} ${path} 期望 HTTP ${expect}，实际 ${res.status} code=${json?.code} message=${json?.message}`
    )
  }
  return json?.data as T
}

/** 分页接口的返回体 */
export interface Page<T> {
  list: T[]
  total: number
}

/** 一次性拿全量（E2E 的数据量很小，翻页在用例里没有价值） */
export async function listAll<T>(path: string, token: string): Promise<T[]> {
  const sep = path.includes('?') ? '&' : '?'
  const page = await api<Page<T>>('GET', `${path}${sep}page=1&size=100`, { token })
  return page.list ?? []
}