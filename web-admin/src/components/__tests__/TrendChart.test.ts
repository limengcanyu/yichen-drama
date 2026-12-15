import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent } from 'vue'

import TrendChart from '../TrendChart.vue'
import type { TrendSeries } from '../trend'

/**
 * 折线趋势图（P17-01）。
 *
 * 三个页面原本各写一套 SVG / hover / tooltip。抽出来之后要守住的是：
 * 轴线与序列的对应关系、空态、tooltip 的读数、以及同页多图不撞渐变 id。
 */
const dates = ['2026-12-11', '2026-12-12', '2026-12-13', '2026-12-14', '2026-12-15']
const plays: TrendSeries = {
  key: 'plays',
  label: '播放',
  color: 'var(--yc-primary)',
  values: [2, 0, 5, 3, 7],
  area: true,
}
const revenue: TrendSeries = {
  key: 'revenue',
  label: '充值',
  color: 'var(--yc-success)',
  values: [100, 0, 250, 180, 400],
  format: (v) => `¥${(v / 100).toFixed(2)}`,
}

/** jsdom 里没有布局，getBoundingClientRect 恒为 0；hover 要自己喂一个宽度。 */
function stubRect(wrapper: ReturnType<typeof mount>, width = 200) {
  const plot = wrapper.find('.plot').element as HTMLElement
  plot.getBoundingClientRect = () =>
    ({ left: 0, top: 0, right: width, bottom: 160, width, height: 160, x: 0, y: 0, toJSON: () => ({}) }) as DOMRect
}

describe('TrendChart 趋势图', () => {
  it('x 轴按日期出一排标签，最后一天写「今天」', () => {
    const wrapper = mount(TrendChart, { props: { dates, series: [plays] } })
    const labels = wrapper.findAll('.x-axis span').map((n) => n.text())
    expect(labels).toHaveLength(dates.length)
    expect(labels[labels.length - 1]).toBe('今天')
  })

  it('单序列只有左轴；传了 rightFormat 才出右轴', () => {
    const one = mount(TrendChart, { props: { dates, series: [plays] } })
    expect(one.findAll('.axis')).toHaveLength(1)
    expect(one.find('.axis-right').exists()).toBe(false)

    const two = mount(TrendChart, {
      props: { dates, series: [revenue, plays], rightFormat: (v: number) => `${v} 次` },
    })
    expect(two.find('.axis-right').exists()).toBe(true)
    expect(two.find('.axis-right').text()).toContain('次')
  })

  it('左轴上限用 niceMax 取整，刻度是「上限 / 一半 / 0」', () => {
    const wrapper = mount(TrendChart, { props: { dates, series: [plays] } })
    // 峰值 7 → niceMax 10
    expect(wrapper.findAll('.axis span').map((n) => n.text())).toEqual(['10', '5', '0'])
  })

  it('页面可以自己算上限并指定刻度格式，专题页靠这个把 2.5 挡掉', () => {
    const wrapper = mount(TrendChart, {
      props: { dates, series: [plays], maxValue: 8, leftFormat: (v: number) => v.toFixed(1) },
    })
    expect(wrapper.findAll('.axis span').map((n) => n.text())).toEqual(['8.0', '4.0', '0'])
  })

  it('序列全 0 时出空态，不画空折线', () => {
    const flat = mount(TrendChart, {
      props: { dates, series: [{ ...plays, values: [0, 0, 0, 0, 0] }], emptyText: '近 5 天还没有播放记录' },
    })
    expect(flat.find('.chart').exists()).toBe(false)
    expect(flat.text()).toContain('近 5 天还没有播放记录')
  })

  it('鼠标移动后出 tooltip，读数是当天那条线的值', async () => {
    const wrapper = mount(TrendChart, { props: { dates, series: [revenue] } })
    stubRect(wrapper)
    expect(wrapper.find('.tip').exists()).toBe(false)

    await wrapper.find('.plot').trigger('mousemove', { clientX: 200 })
    await wrapper.vm.$nextTick()

    const tip = wrapper.find('.tip')
    expect(tip.exists()).toBe(true)
    expect(tip.text()).toContain('2026-12-15')
    expect(tip.text()).toContain('¥4.00')

    // 移开就收起来
    await wrapper.find('.plot').trigger('mouseleave')
    expect(wrapper.find('.tip').exists()).toBe(false)
  })

  it('同页两张图的渐变 id 不撞', () => {
    // useId 只在同一个 app 内唯一，所以两张图要挂在同一个宿主里
    const host = defineComponent({
      components: { TrendChart },
      setup: () => ({ dates, series: [plays] }),
      template: '<div><TrendChart :dates="dates" :series="series" /><TrendChart :dates="dates" :series="series" /></div>',
    })
    const wrapper = mount(host)
    const ids = wrapper.findAll('linearGradient').map((n) => n.attributes('id'))
    expect(ids).toHaveLength(2)
    expect(ids[0]).toBeTruthy()
    expect(new Set(ids).size).toBe(2)
  })
})