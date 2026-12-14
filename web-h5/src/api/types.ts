export interface Category {
  id: number
  name: string
}

export interface DramaBrief {
  id: number
  title: string
  slug: string
  subtitle?: string
  coverUrl?: string
  totalEpisodes: number
  heat: number
}

export interface Episode {
  id: number
  no: number
  title: string
  durationSec: number
  free: boolean
  coinPrice: number
  locked: boolean
}

export interface DramaDetail {
  id: number
  title: string
  slug: string
  subtitle?: string
  description?: string
  coverUrl?: string
  totalEpisodes: number
  heat: number
  episodes: Episode[]
  /** 当前登录用户是否在追；未登录恒为 false */
  favorited?: boolean
}

export interface RankingItem {
  rank: number
  drama: DramaBrief
}

export interface RankingsResult {
  type: 'hot' | 'new'
  /** 榜单中文标题由后端给，前端不写死 */
  title: string
  items: RankingItem[]
}

export interface TheaterSection {
  category: Category
  /** 该分类上线剧总数，用于「查看全部 (N)」 */
  total: number
  dramas: DramaBrief[]
}

export interface TheaterResult {
  perCategory: number
  sections: TheaterSection[]
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
}

export interface UserInfo {
  id: number
  nickname: string
  phone: string
  avatarUrl?: string
}

export interface LoginResult {
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: UserInfo
}

export interface SmsCodeResult {
  expireIn: number
  debugCode?: string
}

export interface HistoryItem {
  dramaId: number
  title: string
  coverUrl?: string
  episodeNo: number
  positionSec: number
  durationSec: number
  percent: number
  finished: boolean
  watchedAt: number
}

export interface DramaProgress {
  dramaId: number
  episodeNo: number
  positionSec: number
  percent: number
  finished: boolean
}

export interface FavoriteItem {
  dramaId: number
  title: string
  subtitle?: string
  coverUrl?: string
  totalEpisodes: number
  heat: number
  favoritedAt: number
}

export interface WalletAccount {
  balance: number
  totalEarned: number
  totalSpent: number
}

export interface CoinFlow {
  id: number
  bizType: 'REGISTER_GIFT' | 'EPISODE_UNLOCK' | 'RECHARGE' | string
  /** 正为收入，负为支出 */
  amount: number
  balanceAfter: number
  remark: string
  createdAt: number
}

export interface UnlockResult {
  dramaId: number
  episodeId: number
  episodeNo: number
  unlocked: boolean
  /** 本次没扣币：免费集、0 金币集或之前已解锁 */
  alreadyUnlocked: boolean
  cost: number
  balance: number
}

export interface PlayInfo {
  dramaId: number
  episodeNo: number
  locked: boolean
  coinPrice: number
  masterUrl?: string
  token?: string
  expiresAt?: number
  profiles: string[]
  /** 续播秒数，未登录或没看过为 0 */
  resumeAt?: number
}

export interface RechargePackage {
  id: number
  coins: number
  amountCents: number
  label: string
}

export interface RechargeOrder {
  orderNo: string
  packageId: number
  coins: number
  amountCents: number
  channel: string
  /** 0 待支付 1 已支付 2 已关闭 */
  status: number
  /** Mock 渠道开启且仍待支付时为 true */
  mockPay: boolean
  createdAt: number
  paidAt?: number
}

export interface CollectionBrief {
  id: number
  name: string
  summary?: string
  /** 主视觉用的成员剧，拿它复用 PosterCover（无 coverUrl 时走本地兜底图） */
  coverDramaId: number
  coverUrl?: string
  /** 可见成员数（成员剧下架的不算） */
  dramaCount: number
}

export interface CollectionDetail {
  id: number
  name: string
  summary?: string
  /** 已按运营顺序给全，成员上限 30 */
  dramas: DramaBrief[]
}
