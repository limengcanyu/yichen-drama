

export interface ProgressPayload {
  dramaId: number
  episodeNo: number
  positionSec: number
  durationSec: number
}

export interface ReporterOptions {
  /** 上报间隔，默认 10 秒 */
  intervalMs?: number
  /** 真实发送，登录态与 token 由调用方处理；返回 Promise 用于兜底吞错 */
  send: (payload: ProgressPayload) => Promise<unknown> | void
  /** 时钟，测试可注入 */
  now?: () => number
}

/**
 * 播放进度上报的节流器。
 * 播放中每 10 秒最多报一次；暂停、播完、换集、离开页面走 flush 立刻报。
 * 从这里抽出来是因为「节流」是纯逻辑，值得单测；页面只管在什么时机调用。
 */
export function useProgressReporter(options: ReporterOptions) {
  const intervalMs = options.intervalMs ?? 10_000
  const now = options.now ?? (() => Date.now())
  // null 表示这一集还没报过，不能用 0 当哨兵（时钟可能真的从 0 开始）
  let lastAt: number | null = null

  function fire(payload: ProgressPayload, force: boolean) {
    // 没有时长说明元数据还没到，报了也是错数据
    if (!payload.durationSec) return false
    if (!force && lastAt !== null && now() - lastAt < intervalMs) return false
    lastAt = now()
    const positionSec = Math.floor(payload.positionSec)
    const durationSec = Math.floor(payload.durationSec)
    void Promise.resolve(
      options.send({
        dramaId: payload.dramaId,
        episodeNo: payload.episodeNo,
        positionSec: Math.max(0, positionSec),
        durationSec: Math.max(0, durationSec)
      })
    ).catch(() => undefined)
    return true
  }

  /** 播放中的常规上报：受 10 秒节流 */
  function tick(payload: ProgressPayload) {
    return fire(payload, false)
  }

  /** 暂停/播完/换集/卸载：无视节流，立即上报 */
  function flush(payload: ProgressPayload) {
    return fire(payload, true)
  }

  /** 换集后重置节流窗口，避免新一集第一秒被上一集的计时挡住 */
  function reset() {
    lastAt = null
  }

  function lastReportedAt() {
    return lastAt ?? 0
  }

  return { tick, flush, reset, lastReportedAt }
}

/**
 * 续播点：只有「第一次打开、且正好是入口集」才用服务端的 resumeAt，
 * 之后无论上滑下划还是选集，都从头播。
 */
export function resumeSeekAt(params: {
  explicitStart?: number
  resumePending: boolean
  currentNo: number
  entryNo: number | null
  resumeAt?: number | null
}): { seek: number; resumePending: boolean } {
  if (params.explicitStart !== undefined) {
    return { seek: params.explicitStart, resumePending: params.resumePending }
  }
  if (params.resumePending && params.entryNo === params.currentNo) {
    return { seek: params.resumeAt ?? 0, resumePending: false }
  }
  return { seek: 0, resumePending: params.resumePending }
}