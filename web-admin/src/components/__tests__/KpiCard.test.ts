import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'

import KpiCard from '../KpiCard.vue'

/**
 * 统计卡（P17-01）。
 *
 * 结构与样式都是 P13-02 定的那套 `.card.stat`：图标块 + 标签/数值/说明三行。
 * 抽成组件后要保证四页拿到的东西完全一样，所以断言盯在类名与层级上。
 */
describe('KpiCard 统计卡', () => {
  it('渲染标签、数值与说明', () => {
    const wrapper = mount(KpiCard, { props: { icon: 'wallet', label: '今日充值', value: '¥1,830.00', sub: '2 笔已支付' } })
    expect(wrapper.classes()).toContain('card')
    expect(wrapper.classes()).toContain('stat')
    expect(wrapper.find('.stat-label').text()).toBe('今日充值')
    expect(wrapper.find('.stat-value').text()).toBe('¥1,830.00')
    expect(wrapper.find('.stat-sub').text()).toBe('2 笔已支付')
  })

  it('单位渲染成 small，与数值贴在一起', () => {
    const wrapper = mount(KpiCard, { props: { icon: 'unlock', label: '今日解锁', value: 12, unit: '集' } })
    const small = wrapper.find('.stat-value small')
    expect(small.exists()).toBe(true)
    expect(small.text()).toBe('集')
    // 没传单位时不硬塞一个空标签
    const bare = mount(KpiCard, { props: { icon: 'unlock', label: '今日解锁', value: 12 } })
    expect(bare.find('.stat-value small').exists()).toBe(false)
  })

  it('tone 落到图标块的类上，默认没有 tone 类', () => {
    const warn = mount(KpiCard, { props: { icon: 'unlock', label: 'x', value: 1, tone: 'warning' } })
    expect(warn.find('.stat-icon').classes()).toContain('tone-warning')

    const plain = mount(KpiCard, { props: { icon: 'unlock', label: 'x', value: 1 } })
    expect(plain.find('.stat-icon').classes().filter((c) => c.startsWith('tone-'))).toEqual([])
  })

  it('没有说明就不占那一行', () => {
    const wrapper = mount(KpiCard, { props: { icon: 'play', label: '今日播放集数', value: 88 } })
    expect(wrapper.find('.stat-sub').exists()).toBe(false)
  })

  it('图标尺寸跟着 iconSize 走，洞察页用 18', () => {
    const wrapper = mount(KpiCard, { props: { icon: 'users', label: '观看人数', value: 9, iconSize: 18 } })
    const svg = wrapper.find('.stat-icon svg')
    expect(svg.attributes('width')).toBe('18')
    expect(svg.attributes('height')).toBe('18')
  })
})