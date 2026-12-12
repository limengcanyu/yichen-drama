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

  /** 默认请求超时：移动网络下挂起的连接不会自己结束，用户会一直看到转圈。 */
const DEFAULT_TIMEOUT_MS = 15_000

  let res: Response
  // 超时与调用方传入的 signal 合并：不用 AbortSignal.any，是为了兼容旧版微信 WebView
  const controller = new AbortController()
  let timedOut = false
  const timer = window.setTimeout(() => {
    timedOut = true
    controller.abort()
  }, DEFAULT_TIMEOUT_MS)
  const external = options.signal
  const onExternalAbort = () => controller.abort()
  external?.addEventListener('abort', onExternalAbort)

  try {
    res = await fetch(path, {
      method: options.method ?? 'GET',
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: controller.signal
    })
  } catch (e) {
    if (timedOut) throw new ApiError(-1, 0, '请求超时，请稍后重试')
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ApiError(-1, 0, '网络连接失败，请检查后端是否启动')
  } finally {
    window.clearTimeout(timer)
    external?.removeEventListener('abort', onExternalAbort)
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
