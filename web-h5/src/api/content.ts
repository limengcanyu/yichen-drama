import { request } from './http'
import type {
  Category,
  CollectionBrief,
  CollectionDetail,
  DramaBrief,
  DramaDetail,
  PageResult,
  RankingsResult,
  TheaterResult
} from './types'

export function listCategories(): Promise<Category[]> {
  return request<Category[]>('/api/v1/content/categories')
}

export function listDramas(params: {
  categoryId?: number
  sort?: 'hot' | 'new'
  page?: number
  size?: number
}): Promise<PageResult<DramaBrief>> {
  const query = new URLSearchParams()
  if (params.categoryId) query.set('categoryId', String(params.categoryId))
  if (params.sort) query.set('sort', params.sort)
  query.set('page', String(params.page ?? 1))
  query.set('size', String(params.size ?? 12))
  return request<PageResult<DramaBrief>>(`/api/v1/content/dramas?${query.toString()}`)
}

/** 带 token 时详情里会回带 favorited，未登录不用传 */
export function getDrama(dramaId: number, token?: string | null): Promise<DramaDetail> {
  return request<DramaDetail>(`/api/v1/content/dramas/${dramaId}`, { token })
}

/** 剧名 / 副标题模糊搜索，只出上线剧；keyword 由调用方清洗后传入 */
export function searchDramas(params: {
  keyword: string
  page?: number
  size?: number
}): Promise<PageResult<DramaBrief>> {
  const query = new URLSearchParams()
  query.set('keyword', params.keyword)
  query.set('page', String(params.page ?? 1))
  query.set('size', String(params.size ?? 12))
  return request<PageResult<DramaBrief>>(`/api/v1/content/dramas/search?${query.toString()}`)
}

/** 榜单：一次性给前 N 名（后端夹到 1–20），不分页 */
export function getRankings(type: 'hot' | 'new', limit = 10): Promise<RankingsResult> {
  const query = new URLSearchParams()
  query.set('type', type)
  query.set('limit', String(limit))
  return request<RankingsResult>(`/api/v1/content/rankings?${query.toString()}`)
}

/** 剧场：每个分类露出前 N 部（后端夹到 1–12），只含有上线剧的分类 */
export function getTheater(perCategory = 6): Promise<TheaterResult> {
  const query = new URLSearchParams()
  query.set('perCategory', String(perCategory))
  return request<TheaterResult>(`/api/v1/content/theater?${query.toString()}`)
}

/** 详情页「猜你喜欢」：同分类优先，后端夹到 1–12；剧不存在时回空数组 */
export function getRelatedDramas(dramaId: number, limit = 6): Promise<DramaBrief[]> {
  const query = new URLSearchParams()
  query.set('limit', String(limit))
  return request<DramaBrief[]>(`/api/v1/content/dramas/${dramaId}/related?${query.toString()}`)
}

/** 专题列表：只含上架专题，按运营顺序（P15-01） */
export function listCollections(): Promise<CollectionBrief[]> {
  return request<CollectionBrief[]>('/api/v1/content/collections')
}

/** 专题详情：下架或不存在时后端回 30006 */
export function getCollection(collectionId: number): Promise<CollectionDetail> {
  return request<CollectionDetail>(`/api/v1/content/collections/${collectionId}`)
}
