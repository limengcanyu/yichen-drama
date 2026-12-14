import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

/**
 * 视觉系统守卫（P13-01）。
 *
 * 样式没有类型检查，删掉一个 token 或把某个页面改回硬编码色值，
 * 构建和页面测试都不会报。这里盯住三件事：token 齐、公共类齐、旧色值不回流。
 */
// jsdom 环境下 import.meta.url 不是 file: 协议，按包根目录定位
const css = readFileSync(resolve(process.cwd(), 'src/styles/admin.css'), 'utf8')

describe('后台视觉系统', () => {
  it('颜色与圆角 token 都在 :root 里定义', () => {
    const tokens = [
      '--yc-bg',
      '--yc-surface',
      '--yc-border',
      '--yc-ink',
      '--yc-ink-2',
      '--yc-ink-3',
      '--yc-primary',
      '--yc-success',
      '--yc-warning',
      '--yc-danger',
      '--yc-radius',
      '--yc-shadow-sm',
    ]
    for (const token of tokens) {
      expect(css).toContain(`${token}:`)
    }
  })

  it('页面骨架类由全局提供，页面不再各写一份', () => {
    const classes = ['.page {', '.page-head {', '.cards {', '.card {', '.panel {', '.panel-head {', '.pager {', '.muted {']
    for (const rule of classes) {
      expect(css).toContain(rule)
    }
  })

  it('Element Plus 主色与字号跟着 token 走', () => {
    expect(css).toContain('--el-color-primary: var(--yc-primary)')
    expect(css).toContain('--el-font-size-base: 13px')
  })

  it('玻璃质感的 token 与降级都在（P13-03）', () => {
    for (const token of ['--yc-glass-bg', '--yc-glass-strong', '--yc-glass-border', '--yc-glass-blur']) {
      expect(css).toContain(`${token}:`)
    }
    expect(css).toContain('backdrop-filter: var(--yc-glass-blur)')
    expect(css).toContain('@supports not (backdrop-filter: blur(1px))')
    // 没有合成层时，带 blur 的卡片在软件渲染下会整块不绘制
    expect(css).toContain('transform: translateZ(0)')
  })

  it('表格内部不做玻璃（模糊会让滚动中的数字发虚）', () => {
    const start = css.indexOf('.el-table {')
    const tableBlock = css.slice(start, css.indexOf('}', start))
    expect(tableBlock).not.toContain('backdrop-filter')
    expect(css).toContain('--el-table-bg-color: transparent')
  })

  it('操作列按钮有底色与四个语义变体（P13-06）', () => {
    // 纯描边按钮在表格里像占位符，这里守住「渐变底 + 内高光 + 语义变体」
    expect(css).toContain('.el-button.ops-btn {')
    expect(css).toMatch(/\.el-button\.ops-btn\s*\{[^}]*background: linear-gradient/)
    expect(css).toMatch(/\.el-button\.ops-btn\s*\{[^}]*inset 0 1px 0 rgba\(255, 255, 255/)
    for (const variant of ['ops-btn--icon', 'ops-btn--danger', 'ops-btn--ok', 'ops-btn--neutral']) {
      expect(css).toContain(`.el-button.${variant}`)
    }
    // 禁用态要退回素色，不能保留 hover 的抬升
    expect(css).toMatch(/\.el-button\.ops-btn\.is-disabled\s*\{[^}]*transform: none/)
    // 操作列按钮组左对齐：行与行之间按钮左边缘要齐
    expect(css).toMatch(/\.ops\s*\{[^}]*justify-content: flex-start/)
    // Element 相邻按钮的 12px margin 会和 flex gap 叠加：上架按钮被 tooltip 的 span 包着，
    // 用 `+` 选不中它后面的「删除」，残留的 margin 正好把四个按钮挤到第二行。必须对所有按钮清零。
    expect(css).toMatch(/\.ops \.el-button\s*\{[^}]*margin-left: 0/)
    expect(css).toMatch(/\.ops\s*\{[^}]*gap: 5px/)
  })

  it('表格行高统一在 56（P13-06）', () => {
    // 行高完全由内容撑开时，封面页 75、双行页 60、单行页 47，跨页节奏全乱
    expect(css).toContain('--yc-row-h:')
    expect(css).toMatch(/\.el-table__body tr > td\.el-table__cell\s*\{[^}]*height: var\(--yc-row-h\)/)
    expect(css).toMatch(/\.el-table__body tr > td\.el-table__cell\s*\{[^}]*padding-top: 0/)
  })

  it('旧的硬编码色值没有回流', () => {
    for (const legacy of ['#ebeef5', '#8a8f99', '#a8adb8', '#1f2329']) {
      expect(css).not.toContain(legacy)
    }
  })
})