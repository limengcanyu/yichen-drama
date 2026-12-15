import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref } from 'vue'

/** 假的 Hls：只实现被用到的面，能手动 emit 事件来控制时序。 */
class FakeHls {
  static Events = {
    ERROR: 'hlsError',
    MANIFEST_PARSED: 'hlsManifestParsed',
    LEVEL_SWITCHED: 'hlsLevelSwitched',
    FRAG_BUFFERED: 'hlsFragBuffered',
  }
  static isSupported = () => true
  static instances: FakeHls[] = []

  handlers: Record<string, Array<(event: string, data: unknown) => void>> = {}
  loaded: string[] = []
  attached: HTMLVideoElement[] = []
  destroyed = false
  currentLevel = -1
  nextLevel = -1
  loadLevel = 0
  bandwidthEstimate = 5_000_000
  mainForwardBufferInfo: { len: number } | null = { len: 20 }
  levels = [
    { bitrate: 800_000 },
    { bitrate: 1_400_000 },
    { bitrate: 2_800_000 },
  ]

  constructor(public config: unknown) {
    FakeHls.instances.push(this)
  }

  on(event: string, cb: (event: string, data: unknown) => void) {
    ;(this.handlers[event] ||= []).push(cb)
  }

  loadSource(url: string) {
    this.loaded.push(url)
  }

  attachMedia(el: HTMLVideoElement) {
    this.attached.push(el)
  }

  destroy() {
    this.destroyed = true
  }

  emit(event: string, data: unknown = {}) {
    for (const cb of this.handlers[event] ?? []) cb(event, data)
  }
}

vi.mock('hls.js', () => ({ default: FakeHls }))

const { useEpisodePlayer } = await import('./useEpisodePlayer')

function makeVideo() {
  const el = document.createElement('video')
  el.canPlayType = () => ''
  return el
}

/** 动态 import 是异步的，实例要等一拍才出现 */
async function instanceAt(index: number) {
  await vi.waitFor(() => {
    if (FakeHls.instances.length <= index) throw new Error('hls 实例还没创建')
  })
  return FakeHls.instances[index]
}

function setup() {
  const hooks = { onExpired: vi.fn(), onError: vi.fn() }
  const video = ref<HTMLVideoElement | null>(makeVideo())
  const player = useEpisodePlayer(video, hooks)
  return { player, hooks, video }
}

describe('useEpisodePlayer', () => {
  beforeEach(() => {
    FakeHls.instances = []
    FakeHls.isSupported = () => true
  })

  it('加载流：挂媒、按 startAt seek、回填清晰度', async () => {
    const { player, video } = setup()
    const loading = player.load('https://cdn/a.m3u8', 42, ['1080p', '720p'])
    const instance = await instanceAt(0)

    expect(instance.loaded).toEqual(['https://cdn/a.m3u8'])
    expect(instance.attached).toEqual([video.value])
    instance.emit(FakeHls.Events.MANIFEST_PARSED)

    expect(await loading).toBe(true)
    expect(video.value!.currentTime).toBe(42)
    expect(player.levels.value).toEqual(['1080p', '720p'])
  })

  it('切集后旧实例的迟到回调不改新一集的状态', async () => {
    const { player } = setup()

    const first = player.load('https://cdn/a.m3u8', 0, ['1080p'])
    const old = await instanceAt(0)
    old.emit(FakeHls.Events.MANIFEST_PARSED)
    await first

    const second = player.load('https://cdn/b.m3u8', 0, ['720p'])
    const current = await instanceAt(1)
    expect(old.destroyed).toBe(true)

    // 旧实例这时才回 manifest：不能覆盖新一集的 levels，也不能让 load 误判成功
    old.emit(FakeHls.Events.MANIFEST_PARSED)
    expect(player.levels.value).toEqual([])

    current.emit(FakeHls.Events.MANIFEST_PARSED)
    expect(await second).toBe(true)
    expect(player.levels.value).toEqual(['720p'])
  })

  it('流返回 403 走 onExpired（页面会重签凭证）', async () => {
    const { player, hooks } = setup()
    const loading = player.load('https://cdn/a.m3u8')
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    instance.emit(FakeHls.Events.ERROR, { fatal: true, response: { code: 403 } })
    expect(hooks.onExpired).toHaveBeenCalledTimes(1)
    expect(hooks.onError).not.toHaveBeenCalled()
  })

  it('其它致命错误交给 onError，非致命错误忽略', async () => {
    const { player, hooks } = setup()
    const loading = player.load('https://cdn/a.m3u8')
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    instance.emit(FakeHls.Events.ERROR, { fatal: false, details: 'bufferStalledError' })
    expect(hooks.onError).not.toHaveBeenCalled()

    instance.emit(FakeHls.Events.ERROR, { fatal: true, details: 'manifestLoadError' })
    expect(hooks.onError).toHaveBeenCalledWith('播放出错：manifestLoadError')
  })

  it('旧实例的致命错误不会打扰新一集', async () => {
    const { player, hooks } = setup()

    const first = player.load('https://cdn/a.m3u8')
    const old = await instanceAt(0)
    old.emit(FakeHls.Events.MANIFEST_PARSED)
    await first

    const second = player.load('https://cdn/b.m3u8')
    const current = await instanceAt(1)
    current.emit(FakeHls.Events.MANIFEST_PARSED)
    await second

    old.emit(FakeHls.Events.ERROR, { fatal: true, details: 'late' })
    expect(hooks.onError).not.toHaveBeenCalled()
  })

  it('selectLevel 同时记状态与下发给 hls；销毁后只记状态', async () => {
    const { player } = setup()
    const loading = player.load('https://cdn/a.m3u8', 0, ['1080p'])
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    player.selectLevel(0)
    expect(player.currentLevel.value).toBe(0)
    expect(instance.currentLevel).toBe(0)

    player.destroy()
    player.selectLevel(-1)
    expect(player.currentLevel.value).toBe(-1)
  })

  it('destroy 清空实例与清晰度列表', async () => {
    const { player } = setup()
    const loading = player.load('https://cdn/a.m3u8', 0, ['1080p'])
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    player.destroy()
    expect(instance.destroyed).toBe(true)
    expect(player.levels.value).toEqual([])
    expect(player.currentLevel.value).toBe(-1)
  })

  it('不支持 MSE 时退回原生 src', async () => {
    FakeHls.isSupported = () => false
    const video = ref<HTMLVideoElement | null>(makeVideo())
    video.value!.canPlayType = (type: string) =>
      type === 'application/vnd.apple.mpegurl' ? 'maybe' : ''
    const hooks = { onExpired: vi.fn(), onError: vi.fn() }
    const player = useEpisodePlayer(video, hooks)

    expect(await player.load('https://cdn/native.m3u8', 5, ['auto'])).toBe(true)
    expect(video.value!.src).toContain('native.m3u8')
    expect(player.levels.value).toEqual(['auto'])
    expect(FakeHls.instances.length).toBe(0)
  })

  it('两种方式都不支持时给出可展示的错误', async () => {
    FakeHls.isSupported = () => false
    const { player, hooks } = setup()

    expect(await player.load('https://cdn/a.m3u8')).toBe(false)
    expect(hooks.onError).toHaveBeenCalledWith('当前浏览器不支持 HLS 播放')
  })

  it('setRate 作用在当前 video 上', () => {
    const { player, video } = setup()
    player.setRate(1.5)
    expect(video.value!.playbackRate).toBe(1.5)
  })

  it('开了 capLevelToPlayerSize，手机小屏不拉超清', async () => {
    const { player } = setup()
    const loading = player.load('https://cdn/a.m3u8', 0, ['1080p', '720p'])
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    expect((instance.config as { capLevelToPlayerSize?: boolean }).capLevelToPlayerSize).toBe(true)
  })

  it('手选 720p 后切集，新实例仍是 720p', async () => {
    const { player } = setup()
    const first = player.load('https://cdn/ep1.m3u8', 0, ['1080p', '720p'])
    const a = await instanceAt(0)
    a.emit(FakeHls.Events.MANIFEST_PARSED)
    await first

    player.selectLevel(1)
    expect(a.currentLevel).toBe(1)

    const second = player.load('https://cdn/ep2.m3u8', 0, ['1080p', '720p'])
    const b = await instanceAt(1)
    b.emit(FakeHls.Events.MANIFEST_PARSED)
    await second

    expect(b.currentLevel).toBe(1)
    expect(player.currentLevel.value).toBe(1)
  })

  it('上一集选的是自动，切集后仍交给 hls', async () => {
    const { player } = setup()
    const first = player.load('https://cdn/ep1.m3u8', 0, ['1080p', '720p'])
    const a = await instanceAt(0)
    a.emit(FakeHls.Events.MANIFEST_PARSED)
    await first

    player.selectLevel(1)
    player.selectLevel(-1)

    const second = player.load('https://cdn/ep2.m3u8', 0, ['1080p', '720p'])
    const b = await instanceAt(1)
    b.emit(FakeHls.Events.MANIFEST_PARSED)
    await second

    expect(b.currentLevel).toBe(-1)
    expect(player.currentLevel.value).toBe(-1)
  })

  it('自动模式下缓冲见底且带宽跟不上，让一档', async () => {
    const { player } = setup()
    const loading = player.load('https://cdn/a.m3u8', 0, ['360p', '540p', '720p'])
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    instance.loadLevel = 2
    instance.mainForwardBufferInfo = { len: 3 }
    instance.bandwidthEstimate = 1_000_000 // 低于 2.8Mbps × 0.8
    instance.emit(FakeHls.Events.FRAG_BUFFERED)

    expect(instance.nextLevel).toBe(1)
  })

  it('缓冲够或带宽够时不降档；手动锁档时完全不插手', async () => {
    const { player } = setup()
    const loading = player.load('https://cdn/a.m3u8', 0, ['360p', '540p', '720p'])
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    instance.loadLevel = 2
    instance.mainForwardBufferInfo = { len: 12 }
    instance.bandwidthEstimate = 1_000_000
    instance.emit(FakeHls.Events.FRAG_BUFFERED)
    expect(instance.nextLevel).toBe(-1)

    instance.mainForwardBufferInfo = { len: 2 }
    instance.bandwidthEstimate = 5_000_000
    instance.emit(FakeHls.Events.FRAG_BUFFERED)
    expect(instance.nextLevel).toBe(-1)

    instance.bandwidthEstimate = 500_000
    player.selectLevel(2)
    instance.emit(FakeHls.Events.FRAG_BUFFERED)
    expect(instance.nextLevel).toBe(-1)
  })

  it('LEVEL_SWITCHED 更新实际档位，destroy 归位', async () => {
    const { player } = setup()
    const loading = player.load('https://cdn/a.m3u8', 0, ['360p', '540p'])
    const instance = await instanceAt(0)
    instance.emit(FakeHls.Events.MANIFEST_PARSED)
    await loading

    instance.emit(FakeHls.Events.LEVEL_SWITCHED, { level: 1 })
    expect(player.activeLevel.value).toBe(1)

    player.destroy()
    expect(player.activeLevel.value).toBe(-1)
  })

})