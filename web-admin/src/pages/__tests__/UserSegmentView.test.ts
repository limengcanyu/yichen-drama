import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import type { SegmentsData } from '../../api/types'

vi.mock('../../api/admin', () => ({
  fetchSegments: vi.fn(),
  fetchSegmentMembers: vi.fn(),
  fetchUserPhone: vi.fn(),
}))

// 能力位由服务端下发，这里直接模拟两种身份的清单
const authMock = vi.hoisted(() => ({ capabilities: ['CONTENT_WRITE', 'CONTENT_DELETE', 'COLLECTION_WRITE', 'COLLECTION_DELETE', 'ACCOUNT_MANAGE', 'AUDIT_VIEW', 'PARTITION_MAINTAIN'] as string[] }))
const SUPER_CAPS = ['CONTENT_WRITE', 'CONTENT_DELETE', 'COLLECTION_WRITE', 'COLLECTION_DELETE', 'ACCOUNT_MANAGE', 'AUDIT_VIEW', 'PARTITION_MAINTAIN']
const OPERATOR_CAPS = ['CONTENT_WRITE', 'COLLECTION_WRITE']
vi.mock('../../stores/adminAuth', () => ({
  useAdminAuthStore: () => ({ user: { capabilities: authMock.capabilities } }),
}))

const routerMock = vi.hoisted(() => ({
  query: {} as Record<string, unknown>,
  replace: vi.fn(),
}))

vi.mock('vue-router', () => ({
  useRoute: () => ({ query: routerMock.query }),
  useRouter: () => ({ replace: routerMock.replace }),
}))

import { nextTick } from 'vue'
import { fetchSegmentMembers, fetchSegments, fetchUserPhone } from '../../api/admin'
import UserSegmentView from '../UserSegmentView.vue'

const mocked = vi.mocked(fetchSegments)
const membersMock = vi.mocked(fetchSegmentMembers)
const phoneMock = vi.mocked(fetchUserPhone)

const membersPage = {
  list: [
    {
      uid: 9001,
      nickname: '演示用户 9001',
      phoneMasked: '139****9001',
      status: 1,
      registeredAt: '2026-12-01T10:00:00',
      windowCents: 5000,
      totalCents: 8000,
      windowUnlocks: 0,
      totalUnlocks: 1,
      lastPlayAt: null,
    },
  ],
  total: 1,
  page: 1,
  size: 20,
}

const data: SegmentsData = {
  summary: {
    windowDays: 0,
    users: 310,
    payers: 48,
    payRate: 0.155,
    totalCents: 126000,
    arpuCents: 406,
    arppuCents: 2625,
    avgUnlocks: 1.42,
    newUsers: 310,
    firstPayers: 48,
    firstPayRate: 0.155,
  },
  tiers: [
    { key: 'free', label: '未付费', users: 262, share: 0.845, cents: 0, revenueShare: 0, avgUnlocks: 0.4 },
    { key: 't1', label: '1–9.99 元', users: 20, share: 0.065, cents: 12000, revenueShare: 0.095, avgUnlocks: 1.1 },
    { key: 't2', label: '10–49.99 元', users: 14, share: 0.045, cents: 26000, revenueShare: 0.206, avgUnlocks: 2.2 },
    { key: 't3', label: '50–99.99 元', users: 8, share: 0.026, cents: 28000, revenueShare: 0.222, avgUnlocks: 3.4 },
    { key: 't4', label: '100 元+', users: 6, share: 0.019, cents: 60000, revenueShare: 0.476, avgUnlocks: 5.5 },
  ],
  behaviors: [
    { key: 'silent', label: '沉默（没看也没充）', users: 120, share: 0.387, cents: 0, avgUnlocks: 0 },
    { key: 'free_viewer', label: '只看不付', users: 142, share: 0.458, cents: 0, avgUnlocks: 0.9 },
    { key: 'topup_idle', label: '充值未消费', users: 5, share: 0.016, cents: 3000, avgUnlocks: 0 },
    { key: 'light_payer', label: '轻度付费（1–2 集）', users: 27, share: 0.087, cents: 45000, avgUnlocks: 1.6 },
    { key: 'heavy_payer', label: '重度付费（3 集+）', users: 16, share: 0.052, cents: 78000, avgUnlocks: 4.8 },
  ],
}

const windowData: SegmentsData = {
  ...data,
  summary: {
    ...data.summary,
    windowDays: 30,
    users: 88,
    payers: 19,
    payRate: 0.216,
    totalCents: 96000,
    arpuCents: 1091,
    arppuCents: 5053,
    avgUnlocks: 0.72,
    newUsers: 41,
    firstPayers: 9,
    firstPayRate: 0.22,
  },
}

function mountView() {
  return mount(UserSegmentView, {
    global: { plugins: [ElementPlus] },
  })
}

describe('UserSegmentView 用户分群', () => {
  beforeEach(() => {
    mocked.mockReset()
    membersMock.mockReset()
    phoneMock.mockReset()
    routerMock.replace.mockReset()
    routerMock.query = {}
    authMock.capabilities = SUPER_CAPS
    document.body.innerHTML = ''
  })

  it('KPI 给出注册、付费、ARPPU、ARPU 与人均解锁', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('310')
    expect(text).toContain('48')
    expect(text).toContain('15.5%')
    expect(text).toContain('¥26.25')
    expect(text).toContain('¥4.06')
    expect(text).toContain('¥1260.00')
    expect(text).toContain('1.42')
  })

  it('档位表五行，含金额与收入占比', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    for (const tier of data.tiers) {
      expect(text).toContain(tier.label)
    }
    expect(text).toContain('47.6%')
    expect(text).toContain('¥600.00')
  })

  it('行为群五条都在，「充值未消费」单独提示', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    for (const row of data.behaviors) {
      expect(text).toContain(row.label)
    }
    expect(text).toContain('余额在沉淀')
    expect(wrapper.findAll('.seg-row').length).toBe(5)
  })

  it('没有用户时给空态，不渲染空表', async () => {
    mocked.mockResolvedValue({
      ...data,
      summary: { ...data.summary, users: 0, payers: 0, newUsers: 0, firstPayers: 0 },
      tiers: data.tiers.map((t) => ({ ...t, users: 0, cents: 0, share: 0, revenueShare: 0 })),
      behaviors: data.behaviors.map((b) => ({ ...b, users: 0, cents: 0, share: 0 })),
    })
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('还没有注册用户')
    expect(wrapper.findAll('.seg-row').length).toBe(0)
  })

  it('加载失败给重试入口', async () => {
    mocked.mockRejectedValue(new Error('500'))
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('加载失败')
    expect(wrapper.text()).toContain('重试')
  })

  it('默认全站累计：请求 days=0，副标题与档位表头都是累计口径', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    expect(mocked).toHaveBeenCalledWith(0)
    expect(wrapper.text()).toContain('全站累计口径')
    expect(wrapper.text()).toContain('累计充值档位')
    expect(wrapper.text()).not.toContain('新增注册')
  })

  it('URL 里带 days=30 时按窗口口径请求并渲染新增指标', async () => {
    routerMock.query = { days: '30' }
    mocked.mockResolvedValue(windowData)
    const wrapper = mountView()
    await flushPromises()

    expect(mocked).toHaveBeenCalledWith(30)
    const text = wrapper.text()
    expect(text).toContain('近 30 天内')
    expect(text).toContain('窗口内充值档位')
    expect(text).toContain('新增注册')
    expect(text).toContain('首充 9 人（22%）')
  })

  it('切到近 90 天：写回 URL 并按 90 天重新请求', async () => {
    routerMock.query = { days: '30' }
    mocked.mockResolvedValue(windowData)
    const wrapper = mountView()
    await flushPromises()

    await wrapper.findAll('input[type="radio"]')[2].setValue(true)
    await flushPromises()

    expect(routerMock.replace).toHaveBeenCalledWith({ query: { days: '90' } })
    expect(mocked).toHaveBeenLastCalledWith(90)
  })

  it('点档位行「看名单」按当前口径请求名单，并渲染脱敏号', async () => {
    mocked.mockResolvedValue(data)
    membersMock.mockResolvedValue(membersPage)
    const wrapper = mountView()
    await flushPromises()

    await openFirstDrawer(wrapper)

    expect(membersMock).toHaveBeenCalledWith({ segment: 'free', days: 0, page: 1, size: 20 })
    expect(wrapper.text()).toContain('139****9001')
    expect(wrapper.text()).not.toContain('13900009001')
  })

  it('超管点「完整号」后才显示明文', async () => {
    mocked.mockResolvedValue(data)
    membersMock.mockResolvedValue(membersPage)
    phoneMock.mockResolvedValue({ uid: 9001, phone: '13900009001' })
    const wrapper = mountView()
    await flushPromises()

    await openFirstDrawer(wrapper)
    const reveal = findButton(wrapper, '完整号')
    expect(reveal).not.toBeNull()
    await reveal!.trigger('click')
    await flushPromises()

    expect(phoneMock).toHaveBeenCalledWith(9001)
    expect(wrapper.text()).toContain('13900009001')
  })

  it('运营角色不渲染「完整号」按钮', async () => {
    authMock.capabilities = OPERATOR_CAPS
    mocked.mockResolvedValue(data)
    membersMock.mockResolvedValue(membersPage)
    const wrapper = mountView()
    await flushPromises()

    await openFirstDrawer(wrapper)

    expect(wrapper.text()).toContain('139****9001')
    expect(findButton(wrapper, '完整号')).toBeNull()
  })

  it('名单超过一页时翻页带 page=2', async () => {
    mocked.mockResolvedValue(data)
    membersMock.mockResolvedValue({ ...membersPage, total: 25 })
    const wrapper = mountView()
    await flushPromises()

    await openFirstDrawer(wrapper)
    const next = wrapper.find('.btn-next')
    expect(next.exists()).toBe(true)
    await next.trigger('click')
    await flushPromises()

    expect(membersMock).toHaveBeenLastCalledWith({ segment: 'free', days: 0, page: 2, size: 20 })
  })

  async function openFirstDrawer(wrapper: ReturnType<typeof mountView>) {
    const button = wrapper.findAll('button').find((b) => b.text() === '看名单')
    expect(button).toBeTruthy()
    await button!.trigger('click')
    await flushPromises()
    await nextTick()
    await nextTick()
  }

  function findButton(wrapper: ReturnType<typeof mountView>, text: string) {
    return wrapper.findAll('button').find((b) => b.text().includes(text)) ?? null
  }
})