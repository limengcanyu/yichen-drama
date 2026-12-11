export interface Category {
  id: number
  name: string
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
}

export interface DramaBrief {
  id: number
  title: string
  slug: string
  coverUrl?: string
  categoryId?: number
  totalEpisodes: number
  readyEpisodes: number
  status: number
  publishedAt?: number
  updatedAt?: number
}

export interface AdminEpisode {
  id: number
  no: number
  title?: string
  durationSec: number
  free: boolean
  coinPrice: number
  hasSource: boolean
  status: number
  transcodeError?: string
  updatedAt?: number
}

export interface DramaDetail {
  id: number
  title: string
  slug: string
  subtitle?: string
  categoryId?: number
  coverKey?: string
  coverUrl?: string
  description?: string
  totalEpisodes: number
  status: number
  publishedAt?: number
  updatedAt?: number
  episodes: AdminEpisode[]
}

export interface LoginResult {
  token: string
  expiresAt: number
  displayName: string
  role: string
}

export interface AdminMe {
  id: number
  username: string
  displayName: string
  role: string
  lastLoginAt?: number
}

export interface AdminUser {
  id: number
  username: string
  displayName: string
  role: string
}

export interface UploadTicket {
  key: string
  uploadUrl: string
  expiresInSec: number
}

export interface DramaForm {
  title: string
  subtitle?: string
  categoryId?: number | null
  description?: string
}

export interface EpisodeForm {
  no?: number
  title?: string
  free: boolean
  coinPrice?: number | null
}
export interface AdminAccount {
  id: number
  username: string
  displayName: string
  role: string
  status: number
  lastLoginAt?: number
  createdAt?: number
}

export interface AdminAccountForm {
  username: string
  displayName?: string
  role: string
  password: string
}
