import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import PlayView from './PlayView.vue'
import type { DramaDetail } from '../api/types'

/** 假 hls：isSupported 为 true，MANIFEST_PARSED 立刻触发，让 load() 能走完 */
class FakeHls {
  static Events = { ERROR: 'hlsError', MANIFEST_PARSED: 'hlsManifestParsed' }
  static isSupported = () => true
  handlers: Record<string, Array<(event: string, data: unknown) => void>> = {}
  constructor(public config: unknown) {}
  on(event: string, cb: (event: string, data: unknown) => void) {
    ;(this.handlers[event] ||= []).push(cb)
  }
  loadSource() {}
  attachMedia() {}
  destroy() {}
  emit(event: string, data: unknown = {}) {
    for (const cb of this.handlers[event] ?? []) cb(event, data)
  }
}

vi.mock('hls.js', () => ({ default: FakeHls }))
vi.mock('../api/content', () => ({
  getDrama: vi.fn(),
  getRelatedDramas: vi.fn()
}))
vi.mock('../api/play', () => ({ fetchPlayInfo: vi.fn() }))
vi.mock('../api/playback', () => ({ reportProgress: vi.fn() }))
vi.mock('../api/wallet', () => ({ fetchAccount: vi.fn(), unlockEpisode: vi.fn() }))
vi.mock('../api/favorite', () => ({ toggleFavorite: vi.fn() }))

const contentApi = await import('../api/content')
const playApi = await import('../api/play')
const walletApi = await import('../api/wallet')
const { ApiError } = await import('../api/http')
const { useAuthStore } = await import('../stores/auth')

const Blank = { template: '<div />' }

const detail: DramaDetail = {
  id: 9301,
  title: '隐婚总裁请签字',
  slug: 'demo-9301',
  totalEpisodes: 3,
  heat: 1200,
  episodes: [
    { id: 1, no: 1, title: '契约', durationSec: 30, free: true, coinPrice: 0, locked: false },
    { id: 2, no: 2, title: '反转', durationSec: 30, free: false, coinPrice: 30, locked: false },
    { id: 3, no: 3, title: '终章', durationSec: 30, free: false, coinPrice: 30, locked: false }
  ]
}

const relatedSample = [
  { id: 9302, title: '重生之我在都市当大佬', slug: 'demo-9302', subtitle: '一夜暴富的代价', totalEpisodes: 2, heat: 800 }
]

function flush() {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

/** 打开某一集并等挂载链路走完（getDrama → 播放信息 → hls 挂载） */
async function mountPlayer(episodeNo: string, loggedIn = false) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  if (loggedIn) {
    auth.accessToken = 'token'
    auth.user = { id: 1, nickname: '观众', phone: '13900001111' }
  }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/drama/:dramaId', component: Blank },
      { path: '/play/:dramaId/:episodeNo', component: PlayView },
      { path: '/login', component: Blank },
      { path: '/wallet', component: Blank }
    ]
  })
  await router.push(`/play/9301/${episodeNo}`)
  await router.isReady()

  const wrapper = mount(PlayView, {
    props: { dramaId: '9301', episodeNo },
    global: { plugins: [router, pinia] }
  })
  await flush()
  await flush()
  return { wrapper, router }
}

describe('PlayView 播完推荐', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue(relatedSample)
    vi.mocked(playApi.fetchPlayInfo).mockResolvedValue({
      masterUrl: 'http://localhost/master.m3u8',
      profiles: ['720p'],
      locked: false,
      coinPrice: 0,
      resumeAt: 0
    } as never)
  })

  it('中间集播完走倒计时，不出现全剧终', async () => {
    const { wrapper } = await mountPlayer('1')
    await wrapper.find('video').trigger('ended')
    await flush()

    expect(wrapper.text()).not.toContain('全剧终')
    expect(wrapper.text()).toContain('秒后自动播放')
  })

  it('最后一集播完弹全剧终，并带上猜你喜欢', async () => {
    const { wrapper } = await mountPlayer('3')
    await wrapper.find('video').trigger('ended')
    await flush()

    expect(wrapper.text()).toContain('全剧终')
    expect(contentApi.getRelatedDramas).toHaveBeenCalledWith(9301)
    const cards = wrapper.findAll('.fin-card')
    expect(cards).toHaveLength(1)
    expect(cards[0]!.text()).toContain('重生之我在都市当大佬')
  })

  it('关掉自动连播时，最后一集播完同样弹全剧终（不再卡在最后一帧）', async () => {
    localStorage.setItem('yc.autoplay', '0')
    const { wrapper } = await mountPlayer('3')
    await wrapper.find('video').trigger('ended')
    await flush()

    expect(wrapper.text()).toContain('全剧终')
  })

  it('点推荐卡片进那一部剧的详情页', async () => {
    const { wrapper, router } = await mountPlayer('3')
    await wrapper.find('video').trigger('ended')
    await flush()

    await wrapper.find('.fin-card').trigger('click')
    await flush()
    expect(router.currentRoute.value.path).toBe('/drama/9302')
  })

  it('推荐接口失败时全剧终照常出现，只是没有推荐行', async () => {
    vi.mocked(contentApi.getRelatedDramas).mockRejectedValue(new Error('boom'))
    const { wrapper } = await mountPlayer('3')
    await wrapper.find('video').trigger('ended')
    await flush()

    expect(wrapper.text()).toContain('全剧终')
    expect(wrapper.findAll('.fin-card')).toHaveLength(0)
    expect(wrapper.text()).toContain('回详情看看')
  })
})
describe('PlayView 锁集转化卡片', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue(relatedSample)
    vi.mocked(playApi.fetchPlayInfo).mockResolvedValue({
      masterUrl: '',
      profiles: [],
      locked: true,
      coinPrice: 30,
      resumeAt: 0
    } as never)
    vi.mocked(walletApi.fetchAccount).mockResolvedValue({ balance: 100, totalEarned: 100, totalSpent: 0 })
  })

  it('锁集卡片顶部写清「哪一部、第几集、共几集」', async () => {
    const { wrapper } = await mountPlayer('2')
    expect(wrapper.find('.glass-kicker').text()).toBe('隐婚总裁请签字 · 第 2 集 / 共 3 集')
  })

  it('第一个付费集：副文案说「前 1 集免费已看完」', async () => {
    const { wrapper } = await mountPlayer('2')
    expect(wrapper.find('.glass-tip').text()).toContain('前 1 集免费已看完')
    expect(wrapper.find('.glass-tip').text()).toContain('解锁后永久可看')
  })

  it('不是第一个付费集：不说「免费已看完」', async () => {
    const { wrapper } = await mountPlayer('3')
    expect(wrapper.find('.glass-tip').text()).not.toContain('免费已看完')
    expect(wrapper.find('.glass-tip').text()).toBe('解锁后永久可看')
  })

  it('余额不足时直接给「去充值」，点了进钱包', async () => {
    vi.mocked(walletApi.fetchAccount).mockResolvedValue({ balance: 10, totalEarned: 10, totalSpent: 0 })
    const { wrapper, router } = await mountPlayer('2', true)
    await flush()

    const link = wrapper.find('.balance-link')
    expect(link.exists()).toBe(true)
    await link.trigger('click')
    await flush()
    expect(router.currentRoute.value.path).toBe('/wallet')
  })

  it('余额够时不显示「去充值」', async () => {
    const { wrapper } = await mountPlayer('2', true)
    await flush()
    expect(wrapper.find('.balance-link').exists()).toBe(false)
    expect(wrapper.find('.glass-balance').text()).toContain('余额 100 金币')
  })
})

describe('PlayView 连播付费预告', () => {
  const detailLocked: DramaDetail = {
    ...detail,
    episodes: [
      { id: 1, no: 1, title: '契约', durationSec: 30, free: true, coinPrice: 0, locked: false },
      { id: 2, no: 2, title: '反转', durationSec: 30, free: false, coinPrice: 30, locked: true },
      { id: 3, no: 3, title: '终章', durationSec: 30, free: false, coinPrice: 30, locked: true }
    ]
  }

  const detailFreeNext: DramaDetail = {
    ...detail,
    episodes: [
      { id: 1, no: 1, title: '契约', durationSec: 30, free: true, coinPrice: 0, locked: false },
      { id: 2, no: 2, title: '反转', durationSec: 30, free: true, coinPrice: 0, locked: false }
    ]
  }

  beforeEach(() => {
    localStorage.clear()
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue(relatedSample)
    vi.mocked(playApi.fetchPlayInfo).mockResolvedValue({
      masterUrl: 'http://localhost/master.m3u8',
      profiles: ['720p'],
      locked: false,
      coinPrice: 0,
      resumeAt: 0
    } as never)
    vi.mocked(walletApi.fetchAccount).mockResolvedValue({ balance: 100, totalEarned: 100, totalSpent: 0 })
  })

  it('下一集要解锁：浮层先说清价格，按钮是「去解锁」', async () => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detailLocked)
    const { wrapper } = await mountPlayer('1', true)
    await wrapper.find('video').trigger('ended')
    await flush()

    const box = wrapper.find('.next-count')
    expect(box.exists()).toBe(true)
    expect(box.text()).toContain('第 2 集需 30 金币解锁')
    expect(box.text()).toContain('进入解锁')
    expect(box.text()).toContain('去解锁')
  })

  it('下一集免费：还是「即将播放」「立即播放」', async () => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detailFreeNext)
    const { wrapper } = await mountPlayer('1', true)
    await wrapper.find('video').trigger('ended')
    await flush()

    const box = wrapper.find('.next-count')
    expect(box.text()).toContain('即将播放第 2 集')
    expect(box.text()).toContain('自动播放')
    expect(box.text()).toContain('立即播放')
    expect(box.text()).not.toContain('金币解锁')
  })

  it('未登录时下一集付费：不当成付费预告（那一步是先登录）', async () => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detailLocked)
    const { wrapper } = await mountPlayer('1')
    await wrapper.find('video').trigger('ended')
    await flush()

    const box = wrapper.find('.next-count')
    expect(box.text()).toContain('即将播放第 2 集')
    expect(box.text()).not.toContain('金币解锁')
  })
})

describe('PlayView 播放错误态', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue([])
    vi.mocked(walletApi.fetchAccount).mockResolvedValue({ balance: 100, totalEarned: 100, totalSpent: 0 })
  })

  it('这一集还在转码：说清是第几集，并把进度条收起（拖不动的条别留在屏幕上）', async () => {
    vi.mocked(playApi.fetchPlayInfo).mockRejectedValue(new ApiError(50001, 200, '这一集还在转码'))
    const { wrapper } = await mountPlayer('2', true)

    expect(wrapper.find('.glass-title').text()).toBe('这一集暂时播不了')
    expect(wrapper.find('.glass-detail').text()).toBe('第 2 集还在转码，稍后再来')
    expect(wrapper.find('.progress').exists()).toBe(false)
    expect(wrapper.find('.time').exists()).toBe(false)
  })

  it('这一集暂时播不了时给「看别的集」，点了直接开选集抽屉，不用退回详情页', async () => {
    vi.mocked(playApi.fetchPlayInfo).mockRejectedValue(new ApiError(50001, 200, '这一集还在转码'))
    const { wrapper } = await mountPlayer('2', true)

    const other = wrapper.findAll('.glass-actions button').find((b) => b.text() === '看别的集')
    expect(other).toBeTruthy()
    await other!.trigger('click')

    expect(wrapper.find('.sheet').exists()).toBe(true)
  })

  it('只有一集时不出现「看别的集」——没有别的集可看', async () => {
    vi.mocked(contentApi.getDrama).mockResolvedValue({ ...detail, episodes: [detail.episodes[0]] })
    vi.mocked(playApi.fetchPlayInfo).mockRejectedValue(new ApiError(50001, 200, '这一集还在转码'))
    const { wrapper } = await mountPlayer('1', true)

    expect(wrapper.findAll('.glass-actions button').map((b) => b.text())).toEqual(['回详情页'])
  })

  it('一部剧还没转好码时，底部不写「全 2 集」而是「剪辑中」——别让入口指向空抽屉', async () => {
    vi.mocked(contentApi.getDrama).mockResolvedValue({ ...detail, totalEpisodes: 2, episodes: [] })
    vi.mocked(playApi.fetchPlayInfo).mockRejectedValue(new ApiError(50001, 200, '这一集还在转码'))
    const { wrapper } = await mountPlayer('1', true)

    expect(wrapper.find('.bar-left').text()).toBe('选集 · 剪辑中')
  })
})
