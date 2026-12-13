import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import type { DramaInsightData } from '../../api/types'

const { push } = vi.hoisted(() => ({ push: vi.fn() }))

vi.mock('vue-router', () => ({
  useRoute: () => ({ params: { id: '9301' } }),
  useRouter: () => ({ push }),
}))

vi.mock('../../api/admin', () => ({
  fetchDramaInsight: vi.fn(),
}))

import { fetchDramaInsight } from '../../api/admin'
import DramaInsightView from '../DramaInsightView.vue'

const mocked = vi.mocked(fetchDramaInsight)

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

  it('剧不存在时给可返回的空态', async () => {
    mocked.mockRejectedValue(new Error('404'))
    const wrapper = mountView()
    await flushPromises()

    expect(wrapper.text()).toContain('这部剧不存在或已删除')
    expect(wrapper.text()).toContain('返回列表')
  })
})