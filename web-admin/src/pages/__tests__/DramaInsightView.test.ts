import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import type { DramaInsightData, FunnelData } from '../../api/types'

const { push } = vi.hoisted(() => ({ push: vi.fn() }))

vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { id: '9301' } }),
  useRouter: () => ({ push }),
}))

vi.mock('../../api/admin', () => ({
  fetchDramaInsight: vi.fn(),
  fetchDramaFunnel: vi.fn(),
}))

import { fetchDramaFunnel, fetchDramaInsight } from '../../api/admin'
import DramaInsightView from '../DramaInsightView.vue'

const mocked = vi.mocked(fetchDramaInsight)
const funnelMock = vi.mocked(fetchDramaFunnel)

const data: DramaInsightData = {
  drama: { id: 9301, title: '隐婚总裁请签字', status: 1, totalEpisodes: 3, freeEpisodes: 1 },
  summary: {
    days: 7,
    plays: 42,
    episodes: 18,
    finishes: 12,
    finishRate: 0.286,
    users: 5,
    unlocks: 2,
    avgProgress: 0.612,
  },
  series: [
    { date: '2026-12-11', plays: 0, episodes: 0, finishes: 0, unlocks: 0, users: 0 },
    { date: '2026-12-12', plays: 10, episodes: 4, finishes: 3, unlocks: 2, users: 2 },
    { date: '2026-12-13', plays: 32, episodes: 14, finishes: 9, unlocks: 0, users: 3 },
  ],
  episodes: [
    { no: 1, episodeId: 167, free: true, coinPrice: 0, plays: 20, users: 4, finishes: 8,
      finishRate: 0.4, avgProgress: 0.72, unlocks: 0, reachRate: 1 },
    { no: 2, episodeId: 168, free: false, coinPrice: 30, plays: 12, users: 3, finishes: 4,
      finishRate: 0.333, avgProgress: 0.55, unlocks: 2, reachRate: 0.75 },
    { no: 3, episodeId: 169, free: false, coinPrice: 30, plays: 0, users: 0, finishes: 0,
      finishRate: 0, avgProgress: 0, unlocks: 0, reachRate: 0 },
  ],
}

const funnel: FunnelData = {
  days: 7,
  users: 100,
  approximate: false,
  steps: [
    { key: 'detail_view', label: '进入详情页', users: 100, rate: 1, lost: 0 },
    { key: 'play_start', label: '开始播放', users: 80, rate: 0.8, lost: 20 },
    { key: 'paywall_show', label: '看到付费墙', users: 60, rate: 0.75, lost: 20 },
    { key: 'unlock_click', label: '点击解锁', users: 40, rate: 0.667, lost: 20 },
    { key: 'unlock_success', label: '解锁成功', users: 30, rate: 0.75, lost: 10 },
    { key: 'recharge_paid', label: '充值付费', users: 6, rate: 0.2, lost: 24 },
  ],
}

function mountView() {
  return mount(DramaInsightView, {
    global: {
      plugins: [ElementPlus],
      stubs: { ElTable: true, ElTableColumn: true },
    },
  })
}

describe('DramaInsightView 单剧洞察', () => {
  beforeEach(() => {
    mocked.mockReset()
    funnelMock.mockReset()
    funnelMock.mockResolvedValue(funnel)
  })

  it('渲染剧名与区间汇总指标', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('隐婚总裁请签字')
    expect(text).toContain('共 3 集 · 免费 1 集')
    expect(text).toContain('28.6%')
    expect(text).toContain('61.2%')
    expect(text).toContain('42')
    expect(text).toContain('18')
  })

  it('到达率说明写清分母是人数与区间', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('看过第 1 集的 4 人')
    expect(wrapper.text()).toContain('按人数，不按次数')
  })

  it('跌幅达到阈值才标注', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    expect(text).toContain('↓ 25%')
    expect(text).toContain('↓ 75%')
  })

  it('没人看第 1 集时不给假到达率', async () => {
    mocked.mockResolvedValue({
      ...data,
      episodes: data.episodes.map((ep) => ({ ...ep, users: 0, reachRate: 0 })),
    })
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('还没有人看过第 1 集')
  })

  it('整区间没有播放时趋势区给空态', async () => {
    mocked.mockResolvedValue({
      ...data,
      summary: { ...data.summary, plays: 0, users: 0, episodes: 0, finishes: 0 },
      series: data.series.map((p) => ({ ...p, plays: 0, users: 0, episodes: 0, finishes: 0 })),
      episodes: data.episodes.map((ep) => ({
        ...ep,
        plays: 0,
        users: 0,
        finishes: 0,
        reachRate: 0,
        finishRate: 0,
        avgProgress: 0,
        unlocks: 0,
      })),
    })
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('近 7 天还没有播放记录')
  })

  it('漏斗六步按顺序渲染，人数与相对转化率齐全', async () => {
    mocked.mockResolvedValue(data)
    const wrapper = mountView()
    await flushPromises()

    const text = wrapper.text()
    for (const step of funnel.steps) {
      expect(text).toContain(step.label)
    }
    expect(text).toContain('100 人')
    expect(text).toContain('6 人')
    expect(text).toContain('80%')
    expect(text).toContain('20%')
    expect(text).toContain('-24')
    expect(text).toContain('严格口径')
  })

  it('漏斗第一步为 0 时给空态而不是六条空条', async () => {
    mocked.mockResolvedValue(data)
    funnelMock.mockResolvedValue({
      ...funnel,
      users: 0,
      steps: funnel.steps.map((step) => ({ ...step, users: 0, lost: 0 })),
    })
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('还没有详情页曝光')
  })

  it('人数被截断时提示数字是下界', async () => {
    mocked.mockResolvedValue(data)
    funnelMock.mockResolvedValue({ ...funnel, approximate: true })
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('超过 5 万')
  })

  it('漏斗取数失败不影响上方播放数据', async () => {
    mocked.mockResolvedValue(data)
    funnelMock.mockRejectedValue(new Error('500'))
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('隐婚总裁请签字')
    expect(wrapper.text()).toContain('还没有详情页曝光')
  })

  it('剧不存在时给可返回的空态', async () => {
    mocked.mockRejectedValue(new Error('404'))
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('这部剧不存在或已删除')
    expect(wrapper.text()).toContain('返回列表')
  })
})