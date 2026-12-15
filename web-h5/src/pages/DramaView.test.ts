import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import DramaView from './DramaView.vue'
import type { DramaDetail } from '../api/types'

vi.mock('../api/content', () => ({
  getDrama: vi.fn(),
  getRelatedDramas: vi.fn()
}))

vi.mock('../api/favorite', () => ({
  toggleFavorite: vi.fn()
}))

vi.mock('../api/playback', () => ({
  fetchDramaProgress: vi.fn()
}))

const contentApi = await import('../api/content')
const playbackApi = await import('../api/playback')
const { useAuthStore } = await import('../stores/auth')

const Blank = { template: '<div />' }

const detail: DramaDetail = {
  id: 9301,
  title: '隐婚三年',
  slug: 'demo-9301',
  totalEpisodes: 2,
  heat: 1200,
  episodes: [
    { id: 1, no: 1, title: '契约', durationSec: 120, free: true, coinPrice: 0, locked: false },
    { id: 2, no: 2, title: '反转', durationSec: 120, free: false, coinPrice: 30, locked: true }
  ]
}

async function mountDetail(loggedIn: boolean) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.accessToken = loggedIn ? 'token' : ''
  auth.user = loggedIn ? { id: 1, nickname: '观众', phone: '13900001111' } : null

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/drama/:dramaId', component: DramaView },
      { path: '/play/:dramaId/:no', component: Blank },
      { path: '/login', component: Blank }
    ]
  })
  await router.push('/drama/9301')
  await router.isReady()

  const wrapper = mount(DramaView, {
    props: { dramaId: '9301' },
    global: { plugins: [router, pinia], stubs: { RouterLink: { template: '<a><slot /></a>' } } }
  })
  await flush()
  return { wrapper, router }
}

function flush() {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

describe('DramaView 选集跳转', () => {
  beforeEach(() => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue([])
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue(null)
  })

  it('已登录点付费集，直接进播放页（解锁在播放页里做）', async () => {
    const { wrapper, router } = await mountDetail(true)
    const eps = wrapper.findAll('.ep')
    expect(eps).toHaveLength(2)

    await eps[1]!.trigger('click')
    await flush()

    expect(router.currentRoute.value.fullPath).toBe('/play/9301/2')
  })

  it('未登录点付费集，先去登录并带上回跳地址', async () => {
    const { wrapper, router } = await mountDetail(false)
    await wrapper.findAll('.ep')[1]!.trigger('click')
    await flush()

    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/drama/9301')
  })

  it('点免费集直接进播放页', async () => {
    const { wrapper, router } = await mountDetail(false)
    await wrapper.findAll('.ep')[0]!.trigger('click')
    await flush()

    expect(router.currentRoute.value.fullPath).toBe('/play/9301/1')
  })
})

describe('DramaView 选集进度标记', () => {
  beforeEach(() => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue([])
  })

  it('登录且有未看完记录：那一集标金色，标题旁写「上次看到第 2 集」', async () => {
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue({
      dramaId: 9301,
      episodeNo: 2,
      positionSec: 12,
      percent: 40,
      finished: false
    })
    const { wrapper } = await mountDetail(true)
    await flush()

    const eps = wrapper.findAll('.ep')
    expect(eps[1]!.classes()).toContain('resume')
    expect(eps[0]!.classes()).not.toContain('resume')
    expect(wrapper.text()).toContain('上次看到第 2 集')
  })

  it('记录已看完就不标，回到原文案', async () => {
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue({
      dramaId: 9301,
      episodeNo: 2,
      positionSec: 30,
      percent: 100,
      finished: true
    })
    const { wrapper } = await mountDetail(true)
    await flush()

    expect(wrapper.findAll('.ep').every((e) => !e.classes().includes('resume'))).toBe(true)
    expect(wrapper.text()).toContain('看过的进度会自动保存')
  })

  it('未登录不请求进度接口', async () => {
    await mountDetail(false)
    await flush()

    expect(playbackApi.fetchDramaProgress).not.toHaveBeenCalled()
  })
})

describe('DramaView 续播按钮', () => {
  beforeEach(() => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue([])
  })

  it('第 2 集没看完：按钮写「继续观看 · 第 2 集」，点了直接进第 2 集', async () => {
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue({
      dramaId: 9301,
      episodeNo: 2,
      positionSec: 12,
      percent: 40,
      finished: false
    })
    const { wrapper, router } = await mountDetail(true)

    const cta = wrapper.find('.start')
    expect(cta.text()).toContain('继续观看 · 第 2 集')

    await cta.trigger('click')
    await flush()
    expect(router.currentRoute.value.fullPath).toBe('/play/9301/2')
  })

  it('第 1 集看完了：按钮指向下一集，不是重看第 1 集', async () => {
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue({
      dramaId: 9301,
      episodeNo: 1,
      positionSec: 30,
      percent: 100,
      finished: true
    })
    const { wrapper, router } = await mountDetail(true)

    const cta = wrapper.find('.start')
    expect(cta.text()).toContain('第 2 集')

    await cta.trigger('click')
    await flush()
    expect(router.currentRoute.value.fullPath).toBe('/play/9301/2')
  })

  it('最后一集也看完了：没有下一集，按钮回到「立即观看」并从第 1 集开始', async () => {
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue({
      dramaId: 9301,
      episodeNo: 2,
      positionSec: 30,
      percent: 100,
      finished: true
    })
    const { wrapper, router } = await mountDetail(true)

    const cta = wrapper.find('.start')
    expect(cta.text()).toContain('立即观看')

    await cta.trigger('click')
    await flush()
    expect(router.currentRoute.value.fullPath).toBe('/play/9301/1')
  })

  it('没有进度记录：按钮就是「立即观看」', async () => {
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue(null)
    const { wrapper } = await mountDetail(true)

    expect(wrapper.find('.start').text()).toContain('立即观看')
  })

  it('一部还没转好码的剧：主按钮禁用写「还在准备中」，不装作能点', async () => {
    vi.mocked(contentApi.getDrama).mockResolvedValue({ ...detail, episodes: [] })
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue(null)
    const { wrapper } = await mountDetail(true)

    const cta = wrapper.find('.start')
    expect(cta.text()).toContain('还在准备中')
    expect(cta.attributes('disabled')).toBeDefined()
    expect(wrapper.text()).toContain('还没有可播的集')
    // 「0 集免费」在没有可播集时是废话
    expect(wrapper.text()).not.toContain('0 集免费')
  })
})

describe('DramaView 猜你喜欢', () => {
  const relatedSample = [
    { id: 9304, title: '闪婚老公是首富', slug: 'demo-9304', subtitle: '一纸婚约藏了三年', totalEpisodes: 2, heat: 1500 }
  ]

  beforeEach(() => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
    vi.mocked(playbackApi.fetchDramaProgress).mockResolvedValue(null)
  })

  it('拉到推荐就渲染区块，点卡片进那一部的详情', async () => {
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue(relatedSample)
    const { wrapper, router } = await mountDetail(false)

    const cards = wrapper.findAll('.rel-card')
    expect(cards).toHaveLength(1)
    expect(cards[0]!.text()).toContain('闪婚老公是首富')
    expect(contentApi.getRelatedDramas).toHaveBeenCalledWith(9301)

    await cards[0]!.trigger('click')
    await flush()
    expect(router.currentRoute.value.path).toBe('/drama/9304')
  })

  it('没有推荐（空数组）时整块不出现', async () => {
    vi.mocked(contentApi.getRelatedDramas).mockResolvedValue([])
    const { wrapper } = await mountDetail(false)

    expect(wrapper.find('.related').exists()).toBe(false)
  })

  it('推荐接口失败只隐藏区块，详情页照常可用', async () => {
    vi.mocked(contentApi.getRelatedDramas).mockRejectedValue(new Error('boom'))
    const { wrapper } = await mountDetail(false)

    expect(wrapper.find('.related').exists()).toBe(false)
    expect(wrapper.findAll('.ep')).toHaveLength(2)
  })
})