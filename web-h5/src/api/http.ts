/** 统一响应体，与后端 Result 对齐。 */
interface Result<T> {
  code: number
  message: string
  data?: T
  traceId?: string
}

export class ApiError extends Error {
  readonly code: number
  readonly httpStatus: number

  constructor(code: number, httpStatus: number, message: string) {
    super(message)
    this.code = code
    this.httpStatus = httpStatus
  }
}

type Options = {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  token?: string | null
  signal?: AbortSignal
}

/** 薄封装：注入 token、解包 Result、非 0 抛 ApiError。401 交给调用方决定是否跳登录。 */
export async function request<T>(path: string, options: Options = {}): Promise<T> {
  const headers: Record<string, string> = {}
  if (options.body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }
  if (options.token) {
    headers.Authorization = `Bearer ${options.token}`
  }

  let res: Response
  try {
    res = await fetch(path, {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal
    })
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(-1, 0, '网络连接失败，请检查后端是否启动')
  }

  const text = await res.text()
  let body: Result<T> | null = null
  try {
    body = text ? (JSON.parse(text) as Result<T>) : null
  } catch {
    throw new ApiError(-1, res.status, `返回内容无法解析（HTTP ${res.status}）`)
  }

  if (!body) {
    throw new ApiError(-1, res.status, `空响应（HTTP ${res.status}）`)
  }
  if (body.code !== 0) {
    throw new ApiError(body.code, res.status, body.message || '请求失败')
  }
  return body.data as T
}
