import { request } from './http'
import type { FavoriteItem, PageResult } from './types'

/** 追剧 / 取消追剧，幂等；返回最终状态与当前追剧总数。 */
export function toggleFavorite(
  token: string | null,
  dramaId: number,
  favorite: boolean
): Promise<{ favorited: boolean; total: number }> {
  return request<{ favorited: boolean; total: number }>('/api/v1/user/favorites', {
    method: 'POST',
    body: { dramaId, favorite },
    token
  })
}

/** 我的追剧（需要登录）。只含在线剧，按收藏时间倒序。 */
export function fetchFavorites(
  token: string | null,
  page = 1,
  size = 20
): Promise<PageResult<FavoriteItem>> {
  return request<PageResult<FavoriteItem>>(
    `/api/v1/user/favorites?page=${page}&size=${size}`,
    { token }
  )
}
