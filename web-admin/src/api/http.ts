import axios, { type AxiosError, type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

export const TOKEN_KEY = 'yc.admin.token'
export const USER_KEY = 'yc.admin.user'

const LOGIN_PATH = '/api/v1/admin/auth/login'

const client = axios.create({ timeout: 20000 })

client.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

client.interceptors.response.use(
  (response) => response.data?.data,
  (error: AxiosError<{ code?: number; message?: string }>) => {
    const status = error.response?.status
    const url = error.config?.url ?? ''
    // 登录接口的 401 是「账号或密码不对」，不能当成会话过期踢回登录页
    const isLogin = url.includes(LOGIN_PATH)
    if (status === 401 && !isLogin) {
      localStorage.removeItem(TOKEN_KEY)
      localStorage.removeItem(USER_KEY)
      import('../router').then(({ default: router }) => {
        if (router.currentRoute.value.path !== '/login') {
          router.replace('/login')
        }
      })
      // 会话已失效：页面马上被路由替换，这里不 reject。
      // 否则每个正在飞的请求都会变成一个 Uncaught (in promise)，控制台一片红。
      return new Promise(() => {})
    }
    const message = error.response?.data?.message || error.message || '请求失败，请稍后再试'
    // 会话校验失败由布局层统一回登录页，这里不再弹一条噪音
    if (!url.includes('/api/v1/admin/auth/me')) {
      ElMessage.error(message)
    }
    return Promise.reject(new Error(message))
  }
)

/** 业务接口统一返回 data，未包装接口（上传直传 S3）用 rawRequest。 */
export function request<T>(config: AxiosRequestConfig): Promise<T> {
  return client.request(config) as unknown as Promise<T>
}

/** 直传对象存储用：不带后台令牌，也不做业务错误解析。 */
export function rawPut(url: string, file: Blob, contentType: string, onProgress?: (percent: number) => void) {
  return axios.put(url, file, {
    headers: { 'Content-Type': contentType },
    timeout: 0,
    onUploadProgress: (event) => {
      if (onProgress && event.total) {
        onProgress(Math.round((event.loaded / event.total) * 100))
      }
    },
  })
}

const fileClient = axios.create({ timeout: 60000 })

fileClient.interceptors.request.use((config) => {
  const token = localStorage.getItem(TOKEN_KEY)
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

/** 错误响应是 Blob（responseType=blob）时，把它读成后端的中文 message。 */
async function readBlobError(data: unknown): Promise<string> {
  if (!(data instanceof Blob)) return ''
  try {
    const text = await data.text()
    const parsed = JSON.parse(text) as { message?: string }
    return parsed.message || ''
  } catch {
    return ''
  }
}

/** 下载文件（CSV 导出）：手动取文件名，业务错误也能读到后端文案。 */
export async function downloadFile(
  url: string,
  params?: Record<string, unknown>,
): Promise<{ blob: Blob; filename: string }> {
  try {
    const response = await fileClient.get(url, { params, responseType: 'blob' })
    const disposition = String(response.headers['content-disposition'] || '')
    const matched = /filename="?([^";]+)"?/.exec(disposition)
    return { blob: response.data as Blob, filename: matched?.[1] || 'download.csv' }
  } catch (error) {
    const axiosError = error as AxiosError
    const message = (await readBlobError(axiosError.response?.data)) || axiosError.message || '导出失败'
    ElMessage.error(message)
    throw new Error(message)
  }
}
