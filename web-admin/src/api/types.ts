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
  /** 按钮级权限清单，服务端下发；前端不自己按角色推 */
  capabilities: string[]
  lastLoginAt?: number
}

export interface AdminUser {
  id: number
  username: string
  displayName: string
  role: string
  capabilities: string[]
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

export interface AdminOrder {
  id: number
  orderNo: string
  uid: number
  phone?: string
  packageId?: number
  coins: number
  amountCents: number
  channel: string
  channelNo?: string
  status: number
  createdAt: number
  paidAt?: number
}

export interface AdminFlow {
  id: number
  uid: number
  phone?: string
  bizType: string
  bizId?: string
  amount: number
  balanceAfter: number
  remark?: string
  createdAt: number
}

export interface AdminDiff {
  id: number
  bizDate: string
  diffType: string
  typeLabel?: string
  refKey: string
  uid?: number
  phone?: string
  expected?: number
  actual?: number
  detail?: string
  status: number
  updatedAt?: number
}

export interface AdminRun {
  id: number
  bizDate: string
  ordersChecked: number
  flowsChecked: number
  accountsChecked: number
  diffs: number
  startedAt?: number
  finishedAt?: number
}

export interface OrderQuery {
  status?: number
  channel?: string
  keyword?: string
  dateFrom?: string
  dateTo?: string
  page: number
  size: number
}

export interface FlowQuery {
  uid?: number
  bizType?: string
  dateFrom?: string
  dateTo?: string
  page: number
  size: number
}

export interface DiffQuery {
  bizDate?: string
  status?: number
  type?: string
  page: number
  size: number
}

export interface DashboardSummary {
  date: string
  revenueCents: number
  paidOrders: number
  unlocks: number
  newUsers: number
  /** 播放次数（播放会话数） */
  plays: number
  finishes: number
  /** 播放集数（用户 × 集去重） */
  episodes: number
  finishRate: number
}

export interface DailyPoint {
  date: string
  revenueCents: number
  paidOrders: number
  unlocks: number
  newUsers: number
  /** 播放次数（播放会话数） */
  plays: number
  finishes: number
  /** 播放集数（用户 × 集去重） */
  episodes: number
}

export interface TopDrama {
  dramaId: number
  title: string
  plays: number
  finishes: number
  episodes: number
  unlocks: number
}

export interface DashboardData {
  summary: DashboardSummary
  series: DailyPoint[]
  topDramas: TopDrama[]
}

/** 单剧洞察的头部卡片 */
export interface DramaInsightCard {
  id: number
  title: string
  coverUrl?: string
  status: number
  totalEpisodes: number
  freeEpisodes: number
}

/** 单剧区间汇总，比率均为 0–1 */
export interface DramaInsightSummary {
  days: number
  plays: number
  episodes: number
  finishes: number
  finishRate: number
  users: number
  unlocks: number
  avgProgress: number
}

/** 单剧每日一个点 */
export interface DramaDailyPoint {
  date: string
  plays: number
  episodes: number
  finishes: number
  unlocks: number
  users: number
}

/** 分集一行；reachRate 以区间内看过第 1 集的人数为分母 */
export interface EpisodeInsight {
  no: number
  episodeId: number
  free: boolean
  coinPrice: number
  plays: number
  users: number
  finishes: number
  finishRate: number
  avgProgress: number
  unlocks: number
  reachRate: number
}

export interface DramaInsightData {
  drama: DramaInsightCard
  summary: DramaInsightSummary
  series: DramaDailyPoint[]
  episodes: EpisodeInsight[]
}

export interface FunnelStep {
  key: string
  label: string
  users: number
  rate: number
  lost: number
}

export interface FunnelData {
  days: number
  users: number
  approximate: boolean
  steps: FunnelStep[]
}

export interface SegmentSummary {
  /** 0 = 全站累计；1–365 = 近 N 天 */
  windowDays: number
  users: number
  payers: number
  payRate: number
  totalCents: number
  arpuCents: number
  arppuCents: number
  avgUnlocks: number
  newUsers: number
  firstPayers: number
  firstPayRate: number
}

export interface SegmentTier {
  key: string
  label: string
  users: number
  share: number
  cents: number
  revenueShare: number
  avgUnlocks: number
}

export interface SegmentBehavior {
  key: string
  label: string
  users: number
  share: number
  cents: number
  avgUnlocks: number
}

export interface SegmentsData {
  summary: SegmentSummary
  tiers: SegmentTier[]
  behaviors: SegmentBehavior[]
}

/** 分群名单里的一个人（P12-02）：手机号只给脱敏值 */
export interface SegmentMember {
  uid: number
  nickname: string
  phoneMasked?: string | null
  status: number
  registeredAt: string
  windowCents: number
  totalCents: number
  windowUnlocks: number
  totalUnlocks: number
  lastPlayAt?: string | null
}

export interface SegmentMembersPage {
  list: SegmentMember[]
  total: number
  page: number
  size: number
}

export interface AdminAuditLog {
  id: number
  adminId: number
  adminName: string
  action: string
  actionLabel: string
  targetType: string
  targetLabel: string
  targetId: string
  detail: string
  ip: string
  createdAt: number
}

export interface AuditQuery {
  adminId?: number
  action?: string
  targetType?: string
  keyword?: string
  dateFrom?: string
  dateTo?: string
  page: number
  size: number
}

export interface AdminPlayLog {
  id: number
  uid: number
  phone?: string
  dramaId: number
  dramaTitle: string
  episodeNo: number
  startedAt: number
  lastAt: number
  maxPositionSec: number
  durationSec: number
  finished: boolean
}

export interface PlayLogQuery {
  dramaId?: number
  uid?: number
  finished?: number
  dateFrom?: string
  dateTo?: string
  page?: number
  size?: number
}

/** play_log 分区状态（P6-06）：healthy 是 pmax 存在 + pmax 为空 + 未来分区齐全的合取。 */
export interface AdminPartition {
  table: string
  existing: string[]
  missing: string[]
  pmaxPresent: boolean
  pmaxHasData: boolean
  aheadMonths: number
  retentionMonths: number
  healthy: boolean
  checkedAt: number
}

/** P19-02 过期分区归档台账，成功与失败都在这个列表里 */
export interface AdminPlayLogArchive {
  month: string
  partition: string
  objectKey: string
  rowCount: number
  byteSize: number
  sha256: string
  status: 'SUCCEEDED' | 'FAILED'
  failReason: string
  createdAt: number
}

export interface AdminCollectionBrief {
  id: number
  name: string
  summary?: string
  status: number
  coverDramaId?: number | null
  dramaCount: number
  coverUrl?: string
  updatedAt?: number
}

export interface AdminCollectionItem {
  dramaId: number
  title: string
  subtitle?: string
  coverUrl?: string
  /** 成员剧的当前状态：0 草稿 1 上线 2 下线。下架后后台仍能看到这一行。 */
  dramaStatus: number
  sort: number
}

export interface AdminCollectionDetail {
  id: number
  name: string
  summary?: string
  coverDramaId?: number | null
  sort: number
  status: number
  items: AdminCollectionItem[]
}

export interface CollectionForm {
  name: string
  summary?: string
  coverDramaId?: number | null
}

/** 专题效果（P16-02）：次数含匿名，人数只算登录；playUsers 是「点过也看过」的交集。 */
export interface CollectionInsightSummary {
  shows: number
  views: number
  clicks: number
  showUsers: number
  viewUsers: number
  clickUsers: number
  playUsers: number
  showToView: number
  viewToClick: number
  clickToPlay: number
}

export interface CollectionDailyPoint {
  date: string
  shows: number
  views: number
  clicks: number
}

export interface CollectionMemberInsight {
  dramaId: number
  title: string
  clicks: number
  clickUsers: number
  playedUsers: number
  clickToPlay: number
}

export interface CollectionInsightData {
  days: number
  id: number
  name: string
  status: number
  summary: CollectionInsightSummary
  daily: CollectionDailyPoint[]
  members: CollectionMemberInsight[]
}
