import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import CollectionView from './CollectionView.vue'
import type { CollectionDetail } from '../api/types'

vi.mock('../api/content', () => ({
  getCollection: vi.fn()
}))

vi.mock('../api/events', () => ({ trackEvent: vi.fn() }))

const contentApi = await import('../api/content')
const { ApiError } = await import('../api/http')

const getCollectionMock = vi.mocked(contentApi.getCollection)
const eventsApi = await import('../api/events')
const trackMock = vi.mocked(eventsApi.trackEvent)

const Blank = { template: '<div />' }

const detail: CollectionDetail = {
  id: 9401,
  name: '先婚后爱',
  summary: '先说结婚，后说爱你',
  dramas: [
    { id: 9304, title: '闪婚老公是首富', slug: 'demo-9304', subtitle: '一纸婚约藏了三年', totalEpisodes: 2, heat: 1500 },
    { id: 9301, title: '隐婚总裁请签字', slug: 'demo-9301', totalEpisodes: 3, heat: 1200 },
    { id: 9305, title: '萌宝来袭', slug: 'demo-9305', totalEpisodes: 2, heat: 600 }
  ]
}

async function mountView() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/collection/:id', name: 'collection', component: CollectionView, props: true },
      { path: '/drama/:dramaId', name: 'drama', component: Blank },
      { path: '/', name: 'home', component: Blank }
    ]
  })
  await router.push('/collection/9401')
  const wrapper = mount(CollectionView, {
    props: { id: '9401' },
    global: { plugins: [router] }
  })
  await flushPromises()
  return { wrapper, router }
}

describe('H5 专题页', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('渲染专题名、一句话文案与成员数', async () => {
    getCollectionMock.mockResolvedValue(detail)
    const { wrapper } = await mountView()
    expect(getCollectionMock).toHaveBeenCalledWith(9401)
    expect(wrapper.find('.title').text()).toBe('先婚后爱')
    expect(wrapper.find('.hint').text()).toBe('先说结婚，后说爱你')
    expect(wrapper.find('.count').text()).toBe('3 部')
  })

  it('剧按接口顺序渲染，卡片沿用首页那套结构', async () => {
    getCollectionMock.mockResolvedValue(detail)
    const { wrapper } = await mountView()
    const cards = wrapper.findAll('.card')
    expect(cards.map((c) => c.find('.name').text())).toEqual([
      '闪婚老公是首富',
      '隐婚总裁请签字',
      '萌宝来袭'
    ])
    // 角标与热度都在封面里，结构和首页一致
    expect(cards[0].find('.badge').text()).toBe('2 集全')
    expect(cards[0].find('.heat').exists()).toBe(true)
    expect(cards[0].find('.poster').exists()).toBe(true)
  })

  it('点卡片进剧详情', async () => {
    getCollectionMock.mockResolvedValue(detail)
    const { wrapper, router } = await mountView()
    await wrapper.findAll('.card')[1].trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/drama/9301')
  })

  it('专题下架或不存在时给空态，不白屏也不给重试', async () => {
    getCollectionMock.mockRejectedValue(new ApiError(30006, 404, '专题不存在或已下架'))
    const { wrapper } = await mountView()
    expect(wrapper.find('.empty-title').text()).toBe('这个专题已下线')
    expect(wrapper.find('.empty-btn').text()).toBe('回首页')
    expect(wrapper.find('.retry').exists()).toBe(false)
    expect(wrapper.findAll('.card')).toHaveLength(0)
  })

  it('网络失败给错误文案，点重试重新请求', async () => {
    getCollectionMock.mockRejectedValueOnce(new ApiError(-1, 0, '网络连接失败，请检查后端是否启动'))
    getCollectionMock.mockResolvedValueOnce(detail)
    const { wrapper } = await mountView()
    expect(wrapper.find('.state').text()).toContain('网络连接失败')
    await wrapper.find('.retry').trigger('click')
    await flushPromises()
    expect(getCollectionMock).toHaveBeenCalledTimes(2)
    expect(wrapper.findAll('.card')).toHaveLength(3)
  })

  it('拿到专题内容后报一次进入，带 collectionId 与页面名', async () => {
    getCollectionMock.mockResolvedValue(detail)
    await mountView()

    expect(trackMock).toHaveBeenCalledTimes(1)
    expect(trackMock).toHaveBeenCalledWith('collection_view', { collectionId: 9401, page: 'collection' })
  })

  it('专题下架不报进入：用户没看到内容，不能算一次有效进入', async () => {
    getCollectionMock.mockRejectedValue(new ApiError(30006, 404, '专题不存在或已下架'))
    await mountView()
    expect(trackMock).not.toHaveBeenCalled()
  })

  it('点剧卡先报点击再跳转，点击带剧 id', async () => {
    getCollectionMock.mockResolvedValue(detail)
    const { wrapper, router } = await mountView()
    trackMock.mockClear()

    await wrapper.findAll('.card')[0].trigger('click')
    await flushPromises()

    expect(trackMock).toHaveBeenCalledWith('collection_click', {
      collectionId: 9401,
      dramaId: 9304,
      page: 'collection'
    })
    expect(router.currentRoute.value.path).toBe('/drama/9304')
  })
})
