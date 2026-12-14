import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import CollectionView from './CollectionView.vue'
import type { CollectionDetail } from '../api/types'

vi.mock('../api/content', () => ({
  getCollection: vi.fn()
}))

const contentApi = await import('../api/content')
const { ApiError } = await import('../api/http')

const getCollectionMock = vi.mocked(contentApi.getCollection)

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
})