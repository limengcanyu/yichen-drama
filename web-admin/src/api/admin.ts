import { request } from './http'
import type {
  AdminEpisode,
  AdminMe,
  Category,
  DramaBrief,
  DramaDetail,
  DramaForm,
  EpisodeForm,
  LoginResult,
  PageResult,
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

export type { AdminEpisode }