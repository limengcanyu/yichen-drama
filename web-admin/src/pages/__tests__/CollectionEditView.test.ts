import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus, { ElMessage, ElMessageBox } from 'element-plus'

vi.mock('../../api/admin', () => ({
  getCollection: vi.fn(),
  listDramas: vi.fn(),
  replaceCollectionItems: vi.fn(),
  updateCollection: vi.fn(),
  setCollectionStatus: vi.fn(),
}))

const routerMock = vi.hoisted(() => ({ push: vi.fn() }))
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { id: '9401' } }),
  useRouter: () => ({ push: routerMock.push }),
}))

import { getCollection, listDramas, replaceCollectionItems } from '../../api/admin'
import CollectionEditView from '../CollectionEditView.vue'

const detailMock = vi.mocked(getCollection)
const dramasMock = vi.mocked(listDramas)
const itemsMock = vi.mocked(replaceCollectionItems)

function item(dramaId: number, title: string, sort: number) {
  return { dramaId, title, coverUrl: undefined, dramaStatus: 1, sort }
}

const items = [item(9304, '闪婚老公是首富', 0), item(9301, '隐婚总裁请签字', 10), item(9305, '萌宝来袭', 20)]

function detail(overrides: Record<string, unknown> = {}) {
  return {
    id: 9401,
    name: '先婚后爱',
    summary: '先说结婚，后说爱你',
    coverDramaId: 9304,
    sort: 10,
    status: 1,
    items,
    ...overrides,
  }
}

async function mountView(data = detail()) {
  detailMock.mockResolvedValue(data as never)
  itemsMock.mockResolvedValue(undefined as never)
  const wrapper = mount(CollectionEditView, { global: { plugins: [ElementPlus] }, attachTo: document.body })
  await flushPromises()
  return wrapper
}

function opsOf(wrapper: Awaited<ReturnType<typeof mountView>>, index: number) {
  const row = wrapper.findAll('.row')[index]
  return row.findAll('.ops button')
}

describe('专题编辑页', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    vi.spyOn(ElMessageBox, 'confirm').mockResolvedValue('confirm' as never)
    vi.spyOn(ElMessage, 'success').mockImplementation(() => undefined as never)
  })

  it('按运营顺序渲染成员，标出当前封面', async () => {
    const wrapper = await mountView()
    const rows = wrapper.findAll('.row')
    expect(rows).toHaveLength(3)
    expect(rows[0].text()).toContain('闪婚老公是首富')
    expect(rows[0].text()).toContain('当前封面')
    expect(rows[1].find('.no').text()).toBe('2')
    expect(detailMock).toHaveBeenCalledWith(9401)
  })

  it('第一行不能上移、最后一行不能下移', async () => {
    const wrapper = await mountView()
    expect(opsOf(wrapper, 0)[0].attributes('disabled')).toBeDefined()
    expect(opsOf(wrapper, 2)[1].attributes('disabled')).toBeDefined()
  })

  it('下移一次就把整张成员表按新顺序重发', async () => {
    const wrapper = await mountView()
    await opsOf(wrapper, 0)[1].trigger('click')
    await flushPromises()
    expect(itemsMock).toHaveBeenCalledTimes(1)
    expect(itemsMock).toHaveBeenCalledWith(9401, [9301, 9304, 9305])
  })

  it('移出成员只改动这张表，剧本身不动', async () => {
    const wrapper = await mountView()
    await opsOf(wrapper, 1)[2].trigger('click')
    await flushPromises()
    expect(ElMessageBox.confirm).toHaveBeenCalled()
    expect(itemsMock).toHaveBeenCalledWith(9401, [9304, 9305])
  })

  it('没有成员时上架按钮禁用', async () => {
    const wrapper = await mountView(detail({ items: [], status: 0, coverDramaId: null }))
    const publish = wrapper.findAll('button').find((btn) => btn.text() === '上架')
    expect(publish?.attributes('disabled')).toBeDefined()
  })

  it('添加剧集只列在线剧，且已在专题里的剧不重复出现', async () => {
    dramasMock.mockResolvedValue({
      list: [
        { id: 9304, title: '闪婚老公是首富', slug: 'a', totalEpisodes: 2, readyEpisodes: 2, status: 1 },
        { id: 9306, title: '午夜来电', slug: 'b', totalEpisodes: 3, readyEpisodes: 3, status: 1 },
      ],
      total: 2,
      page: 1,
      size: 50,
    } as never)
    const wrapper = await mountView()
    const add = wrapper.findAll('button').find((btn) => btn.text().includes('添加剧集'))
    await add?.trigger('click')
    await flushPromises()

    expect(dramasMock).toHaveBeenCalledWith({ status: 1, keyword: undefined, page: 1, size: 50 })
    const candidates = wrapper.findAll('.candidate')
    expect(candidates).toHaveLength(1)
    expect(candidates[0].text()).toContain('午夜来电')
  })
})