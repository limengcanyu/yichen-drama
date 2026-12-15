import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import HomeView from './HomeView.vue'
import type { HistoryItem } from '../api/types'

vi.mock('../api/content', () => ({
  listCategories: vi.fn(),
  listDramas: vi.fn()
}))
vi.mock('../api/playback', () => ({ fetchHistory: vi.fn() }))

const contentApi = await import('../api/content')
const playbackApi = await import('../api/playback')
const { useAuthStore } = await import('../stores/auth')

const Blank = { template: '<div />' }

function historyItem(over: Partial<HistoryItem> = {}): HistoryItem {
  return {
    dramaId: 9301,
    title: '隐婚总裁请签字',
    episodeNo: 2,
    positionSec: 12,
    durationSec: 30,
    percent: 40,
    finished: false,
    watchedAt: 1700000000,
    ...over
  }
}

function flush() {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

async function mountHome(loggedIn: boolean) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.accessToken = loggedIn ? 'token' : null
  auth.user = loggedIn ? { id: 1, nickname: '观众', phone: '13900001111' } : null

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: HomeView },
      { path: '/drama/:dramaId', component: Blank },
      { path: '/play/:dramaId/:episodeNo', component: Blank },
      { path: '/search', component: Blank },
      { path: '/me', component: Blank },
      { path: '/login', component: Blank }
    ]
  })
  await router.push('/')
  await router.isReady()

  const wrapper = mount(HomeView, { global: { plugins: [router, pinia] } })
  await flush()
  await flush()
  return { wrapper, router }
}

describe('首页继续观看', () => {
  beforeEach(() => {
    vi.mocked(contentApi.listCategories).mockResolvedValue([])
    vi.mocked(contentApi.listDramas).mockResolvedValue({ list: [], total: 0, page: 1, size: 12 })
    vi.mocked(playbackApi.fetchHistory).mockResolvedValue({ list: [], total: 0, page: 1, size: 5 })
  })

  it('未登录不发历史请求、不渲染入口', async () => {
    const { wrapper } = await mountHome(false)

    expect(playbackApi.fetchHistory).not.toHaveBeenCalled()
    expect(wrapper.find('.resume').exists()).toBe(false)
  })

  it('有没看完的记录就显示剧名、集数与进度', async () => {
    vi.mocked(playbackApi.fetchHistory).mockResolvedValue({
      list: [historyItem()],
      total: 1,
      page: 1,
      size: 5
    })
    const { wrapper } = await mountHome(true)

    const box = wrapper.find('.resume')
    expect(box.exists()).toBe(true)
    expect(box.text()).toContain('继续观看')
    expect(box.text()).toContain('隐婚总裁请签字')
    expect(box.text()).toContain('看到第 2 集')
    expect(box.text()).toContain('已看 40%')
  })

  it('点整条卡直接进上次那一集，不经过详情页', async () => {
    vi.mocked(playbackApi.fetchHistory).mockResolvedValue({
      list: [historyItem()],
      total: 1,
      page: 1,
      size: 5
    })
    const { wrapper, router } = await mountHome(true)

    await wrapper.find('.resume').trigger('click')
    await flush()
    expect(router.currentRoute.value.fullPath).toBe('/play/9301/2')
  })

  it('最近几部都看完了，退化成「已看完 · 重看」', async () => {
    vi.mocked(playbackApi.fetchHistory).mockResolvedValue({
      list: [
        historyItem({ finished: true, percent: 100 }),
        historyItem({ dramaId: 9302, finished: true, percent: 100 })
      ],
      total: 2,
      page: 1,
      size: 5
    })
    const { wrapper } = await mountHome(true)

    expect(wrapper.find('.resume').text()).toContain('已看完 · 重看')
  })

  it('历史接口失败时入口消失，推荐流不受影响', async () => {
    vi.mocked(playbackApi.fetchHistory).mockRejectedValue(new Error('boom'))
    vi.mocked(contentApi.listDramas).mockResolvedValue({
      list: [
        { id: 9301, title: '隐婚总裁请签字', slug: 'demo-9301', subtitle: '闪婚', totalEpisodes: 3, heat: 1200 }
      ],
      total: 1,
      page: 1,
      size: 12
    })
    const { wrapper } = await mountHome(true)

    expect(wrapper.find('.resume').exists()).toBe(false)
    expect(wrapper.text()).toContain('隐婚总裁请签字')
  })
})
describe('首页错误态', () => {
  beforeEach(() => {
    vi.mocked(contentApi.listCategories).mockResolvedValue([])
    vi.mocked(playbackApi.fetchHistory).mockResolvedValue({ list: [], total: 0, page: 1, size: 5 })
  })

  it('接口挂掉时给一句人话和重试按钮，不把技术报文摊在页面上', async () => {
    vi.mocked(contentApi.listDramas).mockRejectedValueOnce(new Error('空响应（HTTP 500）'))
    const { wrapper } = await mountHome(false)

    const state = wrapper.find('.state')
    expect(state.exists()).toBe(true)
    expect(state.find('.retry').exists()).toBe(true)
    // 失败时不显示「0 部」，那会让人以为真的没有剧
    expect(wrapper.find('.count').exists()).toBe(false)
  })
})
