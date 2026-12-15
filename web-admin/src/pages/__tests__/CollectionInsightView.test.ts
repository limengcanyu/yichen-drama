import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import type { CollectionInsightData } from '../../api/types'

const { push } = vi.hoisted(() => ({ push: vi.fn() }))

vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { id: '9401' } }),
  useRouter: () => ({ push }),
  RouterLink: { template: '<a><slot /></a>' },
}))

vi.mock('../../api/admin', () => ({ fetchCollectionInsight: vi.fn() }))

import { fetchCollectionInsight } from '../../api/admin'
import CollectionInsightView from '../CollectionInsightView.vue'

const mocked = vi.mocked(fetchCollectionInsight)

const data: CollectionInsightData = {
  days: 7,
  id: 9401,
  name: '先婚后爱',
  status: 1,
  summary: {
    shows: 20,
    views: 8,
    clicks: 3,
    showUsers: 12,
    viewUsers: 6,
    clickUsers: 3,
    playUsers: 2,
    showToView: 0.5,
    viewToClick: 0.5,
    clickToPlay: 0.667,
  },
  daily: [
    { date: '2026-12-12', shows: 0, views: 0, clicks: 0 },
    { date: '2026-12-13', shows: 8, views: 3, clicks: 1 },
    { date: '2026-12-14', shows: 12, views: 5, clicks: 2 },
  ],
  members: [
    { dramaId: 9304, title: '闪婚老公是首富', clicks: 2, clickUsers: 2, playedUsers: 1, clickToPlay: 0.5 },
    { dramaId: 9301, title: '隐婚总裁请签字', clicks: 1, clickUsers: 1, playedUsers: 1, clickToPlay: 1 },
  ],
}

async function mountView(payload: CollectionInsightData = data) {
  mocked.mockResolvedValue(payload)
  const wrapper = mount(CollectionInsightView, {
    global: { plugins: [ElementPlus], stubs: { RouterLink: { template: '<a><slot /></a>' } } },
  })
  await flushPromises()
  return wrapper
}

describe('专题效果页', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('进页面按 7 天取数，标题与状态就位', async () => {
    const wrapper = await mountView()
    expect(mocked).toHaveBeenCalledWith(9401, 7)
    expect(wrapper.text()).toContain('先婚后爱')
    expect(wrapper.text()).toContain('已上架')
  })

  it('四段漏斗按曝光、进入、点剧、看过排列，并写明最后一段是人数', async () => {
    const wrapper = await mountView()
    const labels = wrapper.findAll('.funnel-label').map((node) => node.text())
    expect(labels).toEqual(['专题曝光', '进入专题', '点击剧卡', '点过且看过'])

    const rows = wrapper.findAll('.funnel-row')
    expect(rows[0].text()).toContain('20 次')
    expect(rows[0].text()).toContain('12 人')
    expect(rows[3].text()).toContain('2 人')
  })

  it('漏斗条按四段里最大的那段做分母，曝光 0 时后面的条不会被压成空', async () => {
    const wrapper = await mountView({
      ...data,
      summary: { ...data.summary, shows: 0, showUsers: 0, views: 4, clicks: 2 },
    })
    const bars = wrapper.findAll('.funnel-bar i')
    // 4 是最大值，所以进入者满格；曝光 0 仍是空条
    expect(bars[0].attributes('style')).toContain('width: 0%')
    expect(bars[1].attributes('style')).toContain('width: 100%')
    expect(bars[2].attributes('style')).toContain('width: 50%')
  })

  it('趋势 Y 轴只出整数刻度：峰值 5 时是 6 / 3 / 0，不是 5 / 2.5 / 0', async () => {
    const wrapper = await mountView({
      ...data,
      daily: [
        { date: '2026-12-13', shows: 0, views: 5, clicks: 0 },
        { date: '2026-12-14', shows: 0, views: 5, clicks: 0 },
      ],
    })
    const ticks = wrapper.findAll('.y-axis span').map((node) => node.text())
    expect(ticks).toEqual(['6', '3', '0'])
  })

  it('三个转化率用百分比展示', async () => {
    const wrapper = await mountView()
    const rates = wrapper.findAll('.rate').map((node) => node.text().replace(/\s+/g, ''))
    expect(rates).toEqual(['曝光→进入50%', '进入→点剧50%', '点剧→看过66.7%'])
  })

  it('成员表按顺序出全部成员，点剧→看过写成百分比', async () => {
    const wrapper = await mountView()
    const rows = wrapper.findAll('.el-table__body tr')
    expect(rows).toHaveLength(2)
    expect(rows[0].text()).toContain('闪婚老公是首富')
    expect(rows[0].text()).toContain('50%')
    expect(rows[1].text()).toContain('100%')
  })

  it('三个事件全 0 时提示「还没有专题埋点」，不画空折线', async () => {
    const wrapper = await mountView({
      ...data,
      summary: { ...data.summary, shows: 0, views: 0, clicks: 0, showUsers: 0, viewUsers: 0, clickUsers: 0, playUsers: 0 },
      daily: data.daily.map((p) => ({ ...p, shows: 0, views: 0, clicks: 0 })),
    })
    expect(wrapper.text()).toContain('还没有专题埋点')
    expect(wrapper.find('.chart').exists()).toBe(false)
  })

  it('草稿专题提示观众端看不到', async () => {
    const wrapper = await mountView({ ...data, status: 0 })
    expect(wrapper.text()).toContain('草稿专题观众端看不到')
  })

  it('接口失败时给返回列表的出口', async () => {
    mocked.mockRejectedValue(new Error('404'))
    const wrapper = mount(CollectionInsightView, {
    global: { plugins: [ElementPlus], stubs: { RouterLink: { template: '<a><slot /></a>' } } },
  })
    await flushPromises()
    expect(wrapper.text()).toContain('这个专题不存在或已被删除')
  })

  it('切区间会按新天数重新取数', async () => {
    const wrapper = await mountView()
    const radios = wrapper.findAll('.el-radio-button__original-radio')
    await radios[2].setValue(true)
    await flushPromises()
    expect(mocked).toHaveBeenLastCalledWith(9401, 30)
  })
})