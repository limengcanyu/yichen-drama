import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import MeView from './MeView.vue'
import type { HistoryItem } from '../api/types'

vi.mock('../api/playback', () => ({ fetchHistory: vi.fn() }))
vi.mock('../api/favorite', () => ({ fetchFavorites: vi.fn(), toggleFavorite: vi.fn() }))
vi.mock('../api/wallet', () => ({ fetchAccount: vi.fn() }))

const playbackApi = await import('../api/playback')
const favoriteApi = await import('../api/favorite')
const walletApi = await import('../api/wallet')
const { useAuthStore } = await import('../stores/auth')

const Blank = { template: '<div />' }

function historyItem(n: number): HistoryItem {
  return {
    dramaId: 9300 + n,
    title: `剧 ${n}`,
    episodeNo: n,
    positionSec: 10,
    durationSec: 30,
    percent: 33,
    finished: false,
    watchedAt: 1700000000 - n * 60
  }
}

function items(from: number, to: number): HistoryItem[] {
  const list: HistoryItem[] = []
  for (let i = from; i <= to; i += 1) list.push(historyItem(i))
  return list
}

function flush() {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

async function mountMe(loggedIn = true) {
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
      { path: '/me', component: MeView },
      { path: '/play/:dramaId/:no', component: Blank },
      { path: '/drama/:dramaId', component: Blank },
      { path: '/', component: Blank },
      { path: '/login', component: Blank },
      { path: '/wallet', component: Blank }
    ]
  })
  await router.push('/me')
  await router.isReady()

  const wrapper = mount(MeView, { global: { plugins: [router, pinia] } })
  await flush()
  await flush()
  return { wrapper, router }
}

describe('MeView 观看历史分页', () => {
  beforeEach(() => {
    vi.mocked(walletApi.fetchAccount).mockResolvedValue({ balance: 100, totalEarned: 100, totalSpent: 0 })
    vi.mocked(favoriteApi.fetchFavorites).mockResolvedValue({ list: [], total: 0, page: 1, size: 50 })
  })

  it('首屏只拉第 1 页，还有更多时显示「加载更多」', async () => {
    vi.mocked(playbackApi.fetchHistory).mockResolvedValue({ list: items(1, 20), total: 25, page: 1, size: 20 })
    const { wrapper } = await mountMe()

    expect(playbackApi.fetchHistory).toHaveBeenCalledWith('token', 1, 20)
    expect(wrapper.findAll('.item')).toHaveLength(20)
    expect(wrapper.find('.more').exists()).toBe(true)
    expect(wrapper.find('.end').exists()).toBe(false)
  })

  it('点「加载更多」拉第 2 页并追加，不覆盖已有记录', async () => {
    vi.mocked(playbackApi.fetchHistory)
      .mockResolvedValueOnce({ list: items(1, 20), total: 25, page: 1, size: 20 })
      .mockResolvedValueOnce({ list: items(21, 25), total: 25, page: 2, size: 20 })
    const { wrapper } = await mountMe()

    await wrapper.find('.more').trigger('click')
    await flush()
    await flush()

    expect(playbackApi.fetchHistory).toHaveBeenLastCalledWith('token', 2, 20)
    expect(wrapper.findAll('.item')).toHaveLength(25)
    expect(wrapper.find('.more').exists()).toBe(false)
    expect(wrapper.find('.end').text()).toContain('已经到底啦')
  })

  it('总数就等于首批条数时，不显示「加载更多」', async () => {
    vi.mocked(playbackApi.fetchHistory).mockResolvedValue({ list: items(1, 12), total: 12, page: 1, size: 20 })
    const { wrapper } = await mountMe()

    expect(wrapper.find('.more').exists()).toBe(false)
    expect(wrapper.find('.end').exists()).toBe(true)
  })

  it('加载更多失败：列表保留、按钮还能再点', async () => {
    vi.mocked(playbackApi.fetchHistory)
      .mockResolvedValueOnce({ list: items(1, 20), total: 25, page: 1, size: 20 })
      .mockRejectedValueOnce(new Error('boom'))
    const { wrapper } = await mountMe()

    await wrapper.find('.more').trigger('click')
    await flush()
    await flush()

    expect(wrapper.findAll('.item')).toHaveLength(20)
    const more = wrapper.find('.more')
    expect(more.exists()).toBe(true)
    expect((more.element as HTMLButtonElement).disabled).toBe(false)
  })

  it('翻页撞上已展示过的剧：按剧去重，不出现重复卡片', async () => {
    vi.mocked(playbackApi.fetchHistory)
      .mockResolvedValueOnce({ list: items(1, 20), total: 22, page: 1, size: 20 })
      .mockResolvedValueOnce({ list: items(18, 22), total: 22, page: 2, size: 20 })
    const { wrapper } = await mountMe()

    await wrapper.find('.more').trigger('click')
    await flush()
    await flush()

    expect(wrapper.findAll('.item')).toHaveLength(22)
    expect(wrapper.find('.end').text()).toContain('已经到底啦')
  })

  it('没登录时把「登录能得到什么」说清楚，页面不至于只剩一张卡和空气', async () => {
    const { wrapper } = await mountMe(false)
    const perks = wrapper.findAll('.perks li')
    expect(perks.map((li) => li.text())).toEqual([
      expect.stringContaining('追剧收藏'),
      expect.stringContaining('观看历史'),
      expect.stringContaining('金币钱包')
    ])
  })
})
