/**
 * 埋点上报（P10-02）。
 *
 * 只用于「看过 / 点过」这类数据库里没有痕迹的动作：详情页曝光、付费墙曝光、
 * 点解锁、点去充值，以及专题的曝光 / 进入 / 点剧（P16）。播放、解锁、充值本身
 * 已有业务表，不再重复埋点。
 *
 * 三条硬约束：
 * 1. 绝不阻塞主流程——失败静默，不重试，不 toast。
 * 2. 未登录也上报（uid 落 0），后台漏斗只算登录用户，所以匿名的上报不会污染漏斗。
 * 3. page 截断 32 字符，与后端 @Size(32) 对齐，避免一条长 URL 直接把请求打成 400。
 */
export type TrackName =
  | 'detail_view'
  | 'paywall_show'
  | 'unlock_click'
  | 'recharge_click'
  | 'collection_show'
  | 'collection_view'
  | 'collection_click'

const PATH = '/api/v1/events'
const PAGE_MAX = 32
const TOKEN_KEY = 'yc.access'

export interface TrackPayload {
  collectionId?: number
  dramaId?: number
  episodeNo?: number
  page?: string
}

export function trackEvent(name: TrackName, payload: TrackPayload = {}): void {
  try {
    const headers: Record<string, string> = { 'Content-Type': 'application/json' }
    const token = localStorage.getItem(TOKEN_KEY)
    if (token) headers.Authorization = `Bearer ${token}`

    void fetch(PATH, {
      method: 'POST',
      headers,
      keepalive: true,
      body: JSON.stringify({
        name,
        collectionId: payload.collectionId ?? 0,
        dramaId: payload.dramaId ?? 0,
        episodeNo: payload.episodeNo ?? 0,
        page: (payload.page ?? '').slice(0, PAGE_MAX),
      }),
    }).catch(() => undefined)
  } catch {
    // 埋点是旁路，任何异常都不能影响观看
  }
}