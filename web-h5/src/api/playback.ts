import { request } from './http'
import type { HistoryItem, PageResult } from './types'

/** 观看历史（需要登录）。 */
export function fetchHistory(token: string | null, page = 1, size = 20): Promise<PageResult<HistoryItem>> {
  return request<PageResult<HistoryItem>>(`/api/v1/user/history?page=${page}&size=${size}`, { token })
}

/** 上报播放进度（需要登录）。位置只前进不后退，返回值是服务端实际落库的值。 */
export function reportProgress(
  token: string | null,
  payload: { dramaId: number; episodeNo: number; positionSec: number; durationSec: number }
): Promise<{ positionSec: number; finished: boolean }> {
  return request<{ positionSec: number; finished: boolean }>('/api/v1/playback/progress', {
    method: 'POST',
    body: payload,
    token
  })
}
