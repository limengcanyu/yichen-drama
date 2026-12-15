import { ref, type Ref } from 'vue'
import type HlsType from 'hls.js'

export interface PlayerHooks {
  /** 凭证过期（hls 回 403），交给页面决定是否重签 */
  onExpired: () => void
  /** 致命错误，detail 直接可展示 */
  onError: (detail: string) => void
}

/** 前向缓冲低于这个秒数就认为「快见底」，开始考虑降档 */
const BUFFER_FLOOR = 8
/** 带宽估算要低于当前档码率的这个比例才降，避免估算抖一下就开始切 */
const BANDWIDTH_RATIO = 0.8

/**
 * 单实例播放器：一个 <video> 配一个 hls 实例，切集就是换流不换窗口。
 * 所有迟到的回调都用「实例身份」校验挡掉，避免切集后旧实例把新状态改坏。
 *
 * 码率策略（P17-02）：
 * - `capLevelToPlayerSize` 让小屏不拉超清；
 * - 手选的档位记在 `preferred` 里，切集沿用，选「自动」才清空；
 * - 自动模式下缓冲快见底且带宽跟不上时，主动让一档。
 */
export function useEpisodePlayer(video: Ref<HTMLVideoElement | null>, hooks: PlayerHooks) {
  const levels = ref<string[]>([])
  /** 用户的选择：-1 表示自动 */
  const currentLevel = ref(-1)
  /** 实际在播的档位，自动模式下由 hls 改写 */
  const activeLevel = ref(-1)

  let preferred: number | null = null
  let hls: HlsType | null = null

  function destroy() {
    if (hls) {
      hls.destroy()
      hls = null
    }
    levels.value = []
    currentLevel.value = -1
    activeLevel.value = -1
  }

  /** 缓冲快见底且带宽跟不上当前档时让一档；手动锁档时不插手。 */
  function guardBuffer(instance: HlsType) {
    if (instance.currentLevel !== -1) return
    const loadLevel = instance.loadLevel
    if (loadLevel <= 0) return
    const level = instance.levels[loadLevel]
    if (!level) return
    const buffered = instance.mainForwardBufferInfo?.len ?? 0
    if (buffered >= BUFFER_FLOOR) return
    if (instance.bandwidthEstimate >= level.bitrate * BANDWIDTH_RATIO) return
    instance.nextLevel = loadLevel - 1
  }

  /** 加载一条流，startAt>0 时起播即 seek。返回是否成功挂载。 */
  async function load(masterUrl: string, startAt = 0, profiles: string[] = []): Promise<boolean> {
    const el = video.value
    if (!el) return false
    destroy()

    const { default: Hls } = await import('hls.js')

    if (Hls.isSupported()) {
      const instance = new Hls({
        lowLatencyMode: false,
        maxBufferLength: 20,
        // 让 hls 按播放器实际尺寸封顶档位（大屏平板/桌面不会被 ABR 推到超清）。
        // 注意：库里按 max(容器宽, 容器高)×dpr 判定，竖屏容器里的横屏源基本碰不到上限，
        // 所以手机端真正的下限靠下面的缓冲兜底和起步档，不指望这一行。
        capLevelToPlayerSize: true,
      })
      hls = instance
      instance.loadSource(masterUrl)
      instance.attachMedia(el)

      instance.on(Hls.Events.ERROR, (_event, data) => {
        if (hls !== instance || !data.fatal) return
        if (data.response?.code === 403) {
          hooks.onExpired()
        } else {
          hooks.onError(`播放出错：${data.details}`)
        }
      })

      instance.on(Hls.Events.LEVEL_SWITCHED, (_event, data) => {
        if (hls !== instance) return
        activeLevel.value = typeof data.level === 'number' ? data.level : -1
      })

      instance.on(Hls.Events.FRAG_BUFFERED, () => {
        if (hls === instance) guardBuffer(instance)
      })

      await new Promise<void>((resolve) => {
        instance.on(Hls.Events.MANIFEST_PARSED, () => {
          if (hls === instance) {
            levels.value = profiles.slice()
            // 用户上一集手动选的档位继续用，别切一集就偷偷回到自动
            if (preferred != null && preferred < levels.value.length) {
              instance.currentLevel = preferred
              currentLevel.value = preferred
            }
            if (startAt > 0) el.currentTime = startAt
          }
          resolve()
        })
      })
      return hls === instance
    }

    if (el.canPlayType('application/vnd.apple.mpegurl')) {
      levels.value = profiles.slice()
      el.src = masterUrl
      if (startAt > 0) el.currentTime = startAt
      return true
    }

    hooks.onError('当前浏览器不支持 HLS 播放')
    return false
  }

  function selectLevel(index: number) {
    currentLevel.value = index
    preferred = index < 0 ? null : index
    if (!hls) return
    hls.currentLevel = index
  }

  /** 0.75~2.0，登录框外的倍速只作用在当前 <video> 上，切集后要重新应用 */
  function setRate(rate: number) {
    if (video.value) video.value.playbackRate = rate
  }

  return { levels, currentLevel, activeLevel, load, destroy, selectLevel, setRate }
}