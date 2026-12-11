import { ref, type Ref } from 'vue'
import type HlsType from 'hls.js'

export interface PlayerHooks {
  /** 凭证过期（hls 回 403），交给页面决定是否重签 */
  onExpired: () => void
  /** 致命错误，detail 直接可展示 */
  onError: (detail: string) => void
}

/**
 * 单实例播放器：一个 <video> 配一个 hls 实例，切集就是换流不换窗口。
 * 所有迟到的回调都用「实例身份」校验挡掉，避免切集后旧实例把新状态改坏。
 */
export function useEpisodePlayer(video: Ref<HTMLVideoElement | null>, hooks: PlayerHooks) {
  const levels = ref<string[]>([])
  const currentLevel = ref(-1)
  let hls: HlsType | null = null

  function destroy() {
    if (hls) {
      hls.destroy()
      hls = null
    }
    levels.value = []
    currentLevel.value = -1
  }

  /** 加载一条流，startAt>0 时起播即 seek。返回是否成功挂载。 */
  async function load(masterUrl: string, startAt = 0, profiles: string[] = []): Promise<boolean> {
    const el = video.value
    if (!el) return false
    destroy()

    const { default: Hls } = await import('hls.js')

    if (Hls.isSupported()) {
      const instance = new Hls({ lowLatencyMode: false, maxBufferLength: 20 })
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

      await new Promise<void>((resolve) => {
        instance.on(Hls.Events.MANIFEST_PARSED, () => {
          if (hls === instance) {
            levels.value = profiles.slice()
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
    if (!hls) return
    hls.currentLevel = index
  }

  /** 0.75~2.0，登录框外的倍速只作用在当前 <video> 上，切集后要重新应用 */
  function setRate(rate: number) {
    if (video.value) video.value.playbackRate = rate
  }

  return { levels, currentLevel, load, destroy, selectLevel, setRate }
}