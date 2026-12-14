import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import CollectionRail from './CollectionRail.vue'
import type { CollectionBrief } from '../api/types'

vi.mock('../api/content', () => ({
  listCollections: vi.fn()
}))

vi.mock('../api/events', () => ({ trackEvent: vi.fn() }))

vi.mock('../utils/collectionExposure', () => ({
  createCollectionShowWatcher: vi.fn(() => ({ observe: observeMock, disconnect: disconnectMock }))
}))

const observeMock = vi.fn()
const disconnectMock = vi.fn()

const contentApi = await import('../api/content')
const listCollectionsMock = vi.mocked(contentApi.listCollections)

const Blank = { template: '<div />' }

const two: CollectionBrief[] = [
  { id: 9401, name: '先婚后爱', summary: '先说结婚，后说爱你', coverDramaId: 9304, coverUrl: '/c/9401.jpg', dramaCount: 3 },
  { id: 9402, name: '逆袭爽剧', summary: '一路打脸到底', coverDramaId: 9302, dramaCount: 2 }
]

async function mountRail() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'home', component: Blank },
      { path: '/collection/:id', name: 'collection', component: Blank }
    ]
  })
  await router.push('/')
  const wrapper = mount(CollectionRail, { global: { plugins: [router] } })
  await flushPromises()
  return { wrapper, router }
}

describe('H5 专题入口横滑带', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('加载后把每张卡的 id 交给曝光 watcher，卸载时断开', async () => {
    listCollectionsMock.mockResolvedValue(two)
    const { wrapper } = await mountRail()

    expect(observeMock).toHaveBeenCalledTimes(2)
    const ids = observeMock.mock.calls.map((call) => call[1])
    expect(ids).toEqual([9401, 9402])

    wrapper.unmount()
    expect(disconnectMock).toHaveBeenCalled()
  })

  it('首页与剧场各用各的 page，曝光才能分清是哪一屏', async () => {
    listCollectionsMock.mockResolvedValue(two)
    await mountRail()
    const exposure = await import('../utils/collectionExposure')
    expect(vi.mocked(exposure.createCollectionShowWatcher)).toHaveBeenLastCalledWith('home')

    // 剧场页显式传 page="theater"
    const router2 = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', name: 'home', component: Blank }]
    })
    await router2.push('/')
    mount(CollectionRail, { props: { page: 'theater' }, global: { plugins: [router2] } })
    await flushPromises()
    expect(vi.mocked(exposure.createCollectionShowWatcher)).toHaveBeenLastCalledWith('theater')
  })

  it('按接口顺序渲染专题名、一句话与成员数', async () => {
    listCollectionsMock.mockResolvedValue(two)
    const { wrapper } = await mountRail()

    const cards = wrapper.findAll('.ccard')
    expect(cards).toHaveLength(2)
    expect(cards[0].text()).toContain('先婚后爱')
    expect(cards[0].text()).toContain('先说结婚，后说爱你')
    expect(cards[0].text()).toContain('3 部')
    expect(cards[1].text()).toContain('逆袭爽剧')
    expect(wrapper.find('.band-title').text()).toBe('专题')
  })

  it('封面复用剧集封面组件：有 coverUrl 用它，没有走成员剧的本地兜底图', async () => {
    listCollectionsMock.mockResolvedValue(two)
    const { wrapper } = await mountRail()

    const posters = wrapper.findAll('.thumb .poster')
    expect(posters).toHaveLength(2)
    const cards = wrapper.findAll('.ccard')
    expect(cards[0].find('img').attributes('src')).toBe('/c/9401.jpg')
    // 9402 没有 coverUrl：还得出图（本地兜底），不能留空框
    expect(cards[1].find('img').exists()).toBe(true)
    expect(cards[1].find('img').attributes('src')).toContain('9302')
  })

  it('点卡片进专题页', async () => {
    listCollectionsMock.mockResolvedValue(two)
    const { wrapper, router } = await mountRail()

    await wrapper.findAll('.ccard')[1].trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/collection/9402')
  })

  it('没有上架专题时整块不渲染', async () => {
    listCollectionsMock.mockResolvedValue([])
    const { wrapper } = await mountRail()

    expect(wrapper.find('.band').exists()).toBe(false)
    expect(wrapper.find('.band-title').exists()).toBe(false)
  })

  it('请求失败静默不渲染，不在首页正文里报错', async () => {
    listCollectionsMock.mockRejectedValue(new Error('network'))

    const { wrapper } = await mountRail()
    expect(wrapper.find('.band').exists()).toBe(false)
    expect(wrapper.text()).toBe('')
  })

  it('只有一个专题时照常显示', async () => {
    listCollectionsMock.mockResolvedValue([two[0]])
    const { wrapper } = await mountRail()

    expect(wrapper.findAll('.ccard')).toHaveLength(1)
  })
})