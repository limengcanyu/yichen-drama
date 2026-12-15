import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

const src = readFileSync(resolve(process.cwd(), 'src/pages/DashboardView.vue'), 'utf8')
const chart = readFileSync(resolve(process.cwd(), 'src/components/TrendChart.vue'), 'utf8')
const css = readFileSync(resolve(process.cwd(), 'src/styles/admin.css'), 'utf8')

/**
 * 看板页填充守卫（P13-07）。
 *
 * 看板是最后一个并入 `.page--fill` 的页面：整页不滚，趋势图与榜单按 5:6 分剩余高度，
 * 榜单表头固定、行内滚。三处任一漏掉都会退回「整页滚 + 底部留白」。
 */
describe('看板页填充', () => {
  it('页面走 page--fill，并带看板专用修饰类', () => {
    expect(src).toContain('class="page page--fill page--dashboard"')
  })

  it('两块面板各自带权重类，交给 CSS 分高度', () => {
    expect(src).toContain('class="panel panel-chart"')
    expect(src).toContain('class="panel panel-rank"')
  })

  it('榜单包 table-wrap 并绑像素高度，表头才会固定', () => {
    expect(src).toContain('class="table-wrap"')
    expect(src).toContain('useTableFill')
    expect(src).toMatch(/:height="rankHeight"/)
  })

  it('图表高度不再写死，改成跟视口走的 clamp（样式已随 P17-01 移进 TrendChart）', () => {
    // 固定 160 是上一版留下的；纯 100% 又会让大屏把曲线纵向拉长、小屏压成一条
    expect(src).not.toMatch(/height:\s*160px/)
    expect(chart).not.toMatch(/height:\s*160px/)
    // 高度取 --trend-h，兜底值必须是 clamp：纯 100% 会让大屏把曲线纵向拉长、小屏压成一条
    expect(chart).toMatch(/--trend-h,\s*clamp\(\s*150px/)
    expect(chart).toMatch(/\.axis\s*\{[^}]*height:\s*var\(--trend-h/)
    expect(chart).toMatch(/\.plot\s*\{[^}]*height:\s*var\(--trend-h/)
  })

  it('行高交给全局 token，不留 padding 覆盖', () => {
    expect(src).not.toContain('padding: 10px 0')
    expect(css).toContain('--yc-row-h')
  })

  it('趋势面板不参与分配，榜单吃剩余并留最小高度', () => {
    expect(css).toMatch(/\.panel-chart\s*\{[^}]*flex:\s*0 0 auto/)
    expect(css).toMatch(/\.panel-rank\s*\{[^}]*flex:\s*1 1 auto/)
    expect(css).toMatch(/\.panel-rank\s*\{[^}]*min-height/)
  })
})