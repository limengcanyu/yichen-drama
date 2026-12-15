import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'

vi.mock('../../api/admin', () => ({
  listCollections: vi.fn(),
  createCollection: vi.fn(),
  deleteCollection: vi.fn(),
  setCollectionStatus: vi.fn(),
}))

// 能力位由服务端下发，这里直接模拟两种身份的清单
// 能力位由服务端下发，这里直接模拟两种身份的清单
const authMock = vi.hoisted(() => ({ capabilities: ['CONTENT_WRITE', 'CONTENT_DELETE', 'COLLECTION_WRITE', 'COLLECTION_DELETE', 'ACCOUNT_MANAGE', 'AUDIT_VIEW', 'PARTITION_MAINTAIN'] as string[] }))
const OPERATOR_CAPS = ['CONTENT_WRITE', 'COLLECTION_WRITE']
vi.mock('../../stores/adminAuth', () => ({
  useAdminAuthStore: () => ({ user: { capabilities: authMock.capabilities } }),
}))

const routerMock = vi.hoisted(() => ({ push: vi.fn() }))
vi.mock('vue-router', () => ({
  useRouter: () => ({ push: routerMock.push }),
  RouterLink: { template: '<a><slot /></a>' },
}))

import { listCollections } from '../../api/admin'
import CollectionListView from '../CollectionListView.vue'

const listMock = vi.mocked(listCollections)

function page(list: unknown[], total = list.length) {
  return { list, total, page: 1, size: 20 }
}

const published = {
  id: 9401,
  name: '先婚后爱',
  summary: '先说结婚，后说爱你',
  status: 1,
  dramaCount: 3,
  updatedAt: Date.now() - 60_000,
}

const draft = { id: 9403, name: '深夜悬疑', status: 0, dramaCount: 2, updatedAt: Date.now() }

async function mountView(rows = [published, draft]) {
  listMock.mockResolvedValue(page(rows) as never)
  const wrapper = mount(CollectionListView, { global: { plugins: [ElementPlus] } })
  await flushPromises()
  return wrapper
}

describe('专题列表页', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    authMock.capabilities = [...OPERATOR_CAPS, 'CONTENT_DELETE', 'COLLECTION_DELETE',
      'ACCOUNT_MANAGE', 'AUDIT_VIEW', 'PARTITION_MAINTAIN']
  })

  it('初次进页面按「无筛选、第一页、20 条」请求', async () => {
    await mountView()
    expect(listMock).toHaveBeenCalledTimes(1)
    expect(listMock.mock.calls[0][0]).toEqual({ status: undefined, keyword: undefined, page: 1, size: 20 })
  })

  it('列表展示专题名、文案与成员数', async () => {
    const wrapper = await mountView()
    const text = wrapper.text()
    expect(text).toContain('先婚后爱')
    expect(text).toContain('先说结婚，后说爱你')
    expect(text).toContain('3 部')
  })

  it('空专题在列表里就被点出来，不必点进编辑页才发现', async () => {
    const wrapper = await mountView([{ ...draft, dramaCount: 0 }])
    expect(wrapper.text()).toContain('还没有剧')
  })

  it('上架行的动作是「下架」，草稿行的动作是「上架」，两者互斥', async () => {
    const wrapper = await mountView()
    const rows = wrapper.findAll('.el-table__body tr')
    const opsOf = (index: number) => rows[index].findAll('.ops button').map((btn) => btn.text())
    expect(opsOf(0)).toContain('下架')
    expect(opsOf(0)).not.toContain('上架')
    expect(opsOf(1)).toContain('上架')
    expect(opsOf(1)).not.toContain('下架')
  })

  it('每行都有「效果」入口，跳到该专题的数据页', async () => {
    const wrapper = await mountView()
    const ops = wrapper.findAll('.el-table__body tr')[0].findAll('.ops button')
    const entry = ops.find((btn) => btn.text() === '效果')
    expect(entry).toBeTruthy()
    await entry!.trigger('click')
    expect(routerMock.push).toHaveBeenCalledWith('/collections/9401/insight')
  })

  it('成员为 0 时上架按钮禁用，别等后端回 30007', async () => {
    const wrapper = await mountView([{ ...draft, dramaCount: 0 }])
    const publish = wrapper.findAll('button').find((btn) => btn.text() === '上架')
    expect(publish?.attributes('disabled')).toBeDefined()
  })

  it('删除只对有 COLLECTION_DELETE 的身份出现', async () => {
    const asSuper = await mountView()
    expect(asSuper.findAll('button').some((btn) => btn.text() === '删除')).toBe(true)

    authMock.capabilities = OPERATOR_CAPS
    const asOperator = await mountView()
    expect(asOperator.findAll('button').some((btn) => btn.text() === '删除')).toBe(false)
  })
})