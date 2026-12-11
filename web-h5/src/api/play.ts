import { request } from './http'
import type { PlayInfo } from './types'

export function fetchPlayInfo(
  dramaId: number,
  episodeNo: number,
  token?: string | null
): Promise<PlayInfo> {
  return request<PlayInfo>(`/api/v1/play/${dramaId}/episodes/${episodeNo}`, { token })
}
