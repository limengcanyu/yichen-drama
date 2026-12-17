import { downloadFile, request } from './http'
import type {
  AdminCollectionBrief,
  AdminCollectionDetail,
  AdminAccount,
  AdminAuditLog,
  AuditQuery,
  AdminAccountForm,
  AdminDiff,
  AdminFlow,
  AdminOrder,
  AdminPartition,
  AdminPlayLogArchive,
  AdminRun,
  AdminEpisode,
  AdminMe,
  Category,
  CollectionForm,
  CollectionInsightData,
  DashboardData,
  DramaInsightData,
  FunnelData,
  SegmentsData,
  SegmentMembersPage,
  DramaBrief,
  DramaDetail,
  DramaForm,
  DiffQuery,
  EpisodeForm,
  FlowQuery,
  LoginResult,
  OrderQuery,
  PageResult,
  AdminPlayLog,
  PlayLogQuery,
  UploadTicket,
} from './types'

export function login(username: string, password: string) {
  return request<LoginResult>({
    url: '/api/v1/admin/auth/login',
    method: 'POST',
    data: { username, password },
  })
}

export function fetchMe() {
  return request<AdminMe>({ url: '/api/v1/admin/auth/me' })
}

/** 分类接口是公开的，后台也可以用来做下拉。 */
export function fetchCategories() {
  return request<Category[]>({ url: '/api/v1/content/categories' })
}

export function listDramas(params: { status?: number; keyword?: string; page: number; size: number }) {
  return request<PageResult<DramaBrief>>({ url: '/api/v1/admin/dramas', params })
}

export function getDrama(id: number) {
  return request<DramaDetail>({ url: `/api/v1/admin/dramas/${id}` })
}

export function createDrama(form: DramaForm) {
  return request<{ id: number }>({ url: '/api/v1/admin/dramas', method: 'POST', data: form })
}

export function updateDrama(id: number, form: DramaForm) {
  return request<void>({ url: `/api/v1/admin/dramas/${id}`, method: 'PUT', data: form })
}

export function coverTicket(id: number, contentType: string, ext: string) {
  return request<UploadTicket>({
    url: `/api/v1/admin/dramas/${id}/cover-ticket`,
    method: 'POST',
    data: { contentType, ext },
  })
}

export function coverUploaded(id: number, key: string) {
  return request<void>({ url: `/api/v1/admin/dramas/${id}/cover-uploaded`, method: 'POST', data: { key } })
}

export function publishDrama(id: number) {
  return request<void>({ url: `/api/v1/admin/dramas/${id}/publish`, method: 'POST' })
}

export function offlineDrama(id: number) {
  return request<void>({ url: `/api/v1/admin/dramas/${id}/offline`, method: 'POST' })
}

export function deleteDrama(id: number) {
  return request<void>({ url: `/api/v1/admin/dramas/${id}`, method: 'DELETE' })
}

export function createEpisode(dramaId: number, form: EpisodeForm) {
  return request<{ id: number }>({
    url: `/api/v1/admin/dramas/${dramaId}/episodes`,
    method: 'POST',
    data: form,
  })
}

export function updateEpisode(id: number, form: EpisodeForm) {
  return request<void>({ url: `/api/v1/admin/episodes/${id}`, method: 'PUT', data: form })
}

export function episodeTicket(id: number, contentType: string, ext: string) {
  return request<UploadTicket>({
    url: `/api/v1/admin/episodes/${id}/upload-ticket`,
    method: 'POST',
    data: { contentType, ext },
  })
}

export function episodeUploaded(id: number, key: string) {
  return request<{ taskId: number }>({
    url: `/api/v1/admin/episodes/${id}/uploaded`,
    method: 'POST',
    data: { key },
  })
}

export function offlineEpisode(id: number) {
  return request<void>({ url: `/api/v1/admin/episodes/${id}/offline`, method: 'POST' })
}

export function onlineEpisode(id: number) {
  return request<void>({ url: `/api/v1/admin/episodes/${id}/online`, method: 'POST' })
}

export function deleteEpisode(id: number) {
  return request<void>({ url: `/api/v1/admin/episodes/${id}`, method: 'DELETE' })
}

export type { AdminEpisode }
export function listAdmins(params: {
  keyword?: string
  role?: string
  status?: number
  page: number
  size: number
}) {
  return request<PageResult<AdminAccount>>({ url: '/api/v1/admin/admins', params })
}

export function createAdmin(form: AdminAccountForm) {
  return request<{ id: number }>({ url: '/api/v1/admin/admins', method: 'POST', data: form })
}

export function updateAdminStatus(id: number, status: number) {
  return request<void>({ url: `/api/v1/admin/admins/${id}/status`, method: 'PUT', data: { status } })
}

export function updateAdminRole(id: number, role: string) {
  return request<void>({ url: `/api/v1/admin/admins/${id}/role`, method: 'PUT', data: { role } })
}

export function resetAdminPassword(id: number, password: string) {
  return request<void>({ url: `/api/v1/admin/admins/${id}/password`, method: 'PUT', data: { password } })
}

export function listOrders(params: OrderQuery) {
  return request<PageResult<AdminOrder>>({ url: '/api/v1/admin/orders', params })
}

export function listCoinFlows(params: FlowQuery) {
  return request<PageResult<AdminFlow>>({ url: '/api/v1/admin/coin-flows', params })
}

export function listReconcileDiffs(params: DiffQuery) {
  return request<PageResult<AdminDiff>>({ url: '/api/v1/admin/reconcile/diffs', params })
}

export function listReconcileRuns(limit = 10) {
  return request<AdminRun[]>({ url: '/api/v1/admin/reconcile/runs', params: { limit } })
}

export function fetchDashboard(days: number) {
  return request<DashboardData>({ url: '/api/v1/admin/dashboard', params: { days } })
}

/** 单剧洞察：区间概览 + 每日趋势 + 分集到达率（P10-01） */
export function fetchCollectionInsight(id: number, days: number) {
  return request<CollectionInsightData>({ url: `/api/v1/admin/collections/${id}/insight`, params: { days } })
}

export function fetchDramaInsight(id: number, days: number) {
  return request<DramaInsightData>({ url: `/api/v1/admin/dramas/${id}/insight`, params: { days } })
}

export function fetchDramaFunnel(id: number, days: number) {
  return request<FunnelData>({ url: `/api/v1/admin/dramas/${id}/funnel`, params: { days } })
}

/** 用户分群：days 不传或 0 = 全站累计，1–365 = 近 N 天（P12-01）。 */
export function fetchSegments(days = 0) {
  return request<SegmentsData>({ url: '/api/v1/admin/users/segments', params: { days } })
}

/** 分群名单：只回脱敏手机号，口径与分群一致（P12-02）。 */
export function fetchSegmentMembers(query: {
  segment: string
  days: number
  page: number
  size: number
}) {
  return request<SegmentMembersPage>({
    url: '/api/v1/admin/users/segments/members',
    params: query,
  })
}

/** 完整手机号：仅超管，后端会写一条查看审计（P12-02）。 */
export function fetchUserPhone(uid: number) {
  return request<{ uid: number; phone: string }>({ url: `/api/v1/admin/users/${uid}/phone` })
}

export function listAuditLogs(query: AuditQuery) {
  const params = new URLSearchParams()
  if (query.adminId) params.set('adminId', String(query.adminId))
  if (query.action) params.set('action', query.action)
  if (query.targetType) params.set('targetType', query.targetType)
  if (query.keyword) params.set('keyword', query.keyword)
  if (query.dateFrom) params.set('dateFrom', query.dateFrom)
  if (query.dateTo) params.set('dateTo', query.dateTo)
  params.set('page', String(query.page))
  params.set('size', String(query.size))
  return request<PageResult<AdminAuditLog>>({
    url: `/api/v1/admin/audit-logs?${params.toString()}`,
  })
}

export function listPlayLogs(params: PlayLogQuery) {
  return request<PageResult<AdminPlayLog>>({ url: '/api/v1/admin/play-logs', params })
}

/** 导出 CSV：后端最多 1 万行，超限返回 400 与中文提示。 */
export function exportPlayLogs(params: PlayLogQuery) {
  const { page: _page, size: _size, ...rest } = params
  return downloadFile('/api/v1/admin/play-logs/export', rest)
}

export function getPartitionStatus() {
  return request<AdminPartition>({ url: '/api/v1/admin/play-log/partitions' })
}

/** 最近归档记录（P19-02）：运营也能读 */
export function getPlayLogArchives(limit = 20) {
  return request<AdminPlayLogArchive[]>({
    url: '/api/v1/admin/play-log/archives',
    params: { limit },
  })
}

/** 立即补分区：后端仅超管可调，运营会拿到 403。 */
export function repairPartitions() {
  return request<AdminPartition>({
    url: '/api/v1/admin/play-log/partitions/repair',
    method: 'post',
  })
}

// ---- P15 专题 ----

export function listCollections(params: { status?: number; keyword?: string; page: number; size: number }) {
  return request<PageResult<AdminCollectionBrief>>({ url: '/api/v1/admin/collections', params })
}

export function getCollection(id: number) {
  return request<AdminCollectionDetail>({ url: `/api/v1/admin/collections/${id}` })
}

export function createCollection(form: CollectionForm) {
  return request<{ id: number }>({ url: '/api/v1/admin/collections', method: 'POST', data: form })
}

export function updateCollection(id: number, form: CollectionForm) {
  return request<void>({ url: `/api/v1/admin/collections/${id}`, method: 'PUT', data: form })
}

/** 整表替换：数组顺序就是专题顺序。 */
export function replaceCollectionItems(id: number, dramaIds: number[]) {
  return request<void>({ url: `/api/v1/admin/collections/${id}/items`, method: 'PUT', data: { dramaIds } })
}

export function setCollectionStatus(id: number, status: number) {
  return request<void>({ url: `/api/v1/admin/collections/${id}/status`, method: 'PUT', data: { status } })
}

export function deleteCollection(id: number) {
  return request<void>({ url: `/api/v1/admin/collections/${id}`, method: 'DELETE' })
}
