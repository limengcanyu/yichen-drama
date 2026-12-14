import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

// jsdom 环境下 import.meta.url 不是 file: 协议，按包根目录定位
const read = (name: string) => readFileSync(resolve(process.cwd(), `src/pages/${name}.vue`), 'utf8')
const css = readFileSync(resolve(process.cwd(), 'src/styles/admin.css'), 'utf8')

/**
 * 列表页填充守卫（P13-06）。
 *
 * 列表页统一走「内容区不滚 + 表格内部滚」：一屏内装 20 条，表头固定、分页贴底。
 * 三件事任一漏掉都会退回整页滚动，或者只剩 10 条把下半个屏幕空出来。
 */
const LISTS = ['DramaListView', 'OrdersView', 'PlayLogsView', 'AdminUsersView', 'AuditLogsView']

describe('列表页填充', () => {
  it('默认 20 条', () => {
    for (const name of LISTS) {
      const src = read(name)
      expect(src, name).toMatch(/size: 20|ref\(20\)/)
    }
  })

  it('可选项从 20 起，避免默认值不在选项里', () => {
    for (const name of LISTS) {
      const src = read(name)
      if (src.includes('page-sizes')) {
        expect(src, name).toContain(':page-sizes="[10, 20, 50]"')
      }
    }
  })

  it('页面走 page--fill，表格外包 table-wrap 并绑定像素高度', () => {
    for (const name of LISTS) {
      const src = read(name)
      expect(src, name).toContain('page page--fill')
      expect(src, name).toContain('class="table-wrap"')
      expect(src, name).toContain(':height="')
      expect(src, name).toContain('useTableFill')
    }
  })

  it('填充样式覆盖到面板、表格容器与标签页', () => {
    for (const rule of ['.page--fill {', '.page--fill > .panel {', '.page--fill .table-wrap {']) {
      expect(css).toContain(rule)
    }
    expect(css).toMatch(/\.page--fill\s*\{[^}]*overflow: hidden/)
  })

  it('列宽总和收在 1000 以内，1280 屏不横向滚动', () => {
    const widthOf = (src: string) =>
      [...src.matchAll(/(?:min-)?width="(\d+)"/g)].reduce((sum, m) => sum + Number(m[1]), 0)
    for (const name of LISTS) {
      const src = read(name)
      // 订单页三个 tab 各一张表，分段算，否则三张表相加必然超标
      const panes = src.split('el-tab-pane')
      const segments = panes.length > 1 ? panes : [src]
      for (const seg of segments) {
        const total = widthOf(seg)
        if (!total) continue
        expect(total, `${name} 单表列宽合计`).toBeLessThanOrEqual(1000)
      }
    }
  })
})
