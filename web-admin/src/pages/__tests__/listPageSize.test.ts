import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

// jsdom 环境下 import.meta.url 不是 file: 协议，按包根目录定位
const read = (name: string) => readFileSync(resolve(process.cwd(), `src/pages/${name}.vue`), 'utf8')

/**
 * 列表页每页条数守卫（P13-05）。
 *
 * 壳层已锁一屏，条数回到 20 就会把分页器顶到视口外。这里盯住默认条数，
 * 避免以后加页面时顺手把 size 写成 20。
 */
const LISTS = [
  'DramaListView',
  'OrdersView',
  'PlayLogsView',
  'AdminUsersView',
  'AuditLogsView',
]

describe('列表页每页条数', () => {
  it('默认 10 条，不再回到 20', () => {
    for (const name of LISTS) {
      const src = read(name)
      expect(src, name).toMatch(/size: 10|ref\(10\)/)
      expect(src, name).not.toMatch(/size: 20\b/)
    }
  })

  it('可选项从 10 起，避免默认值不在选项里', () => {
    for (const name of LISTS) {
      const src = read(name)
      if (src.includes('page-sizes')) {
        expect(src, name).toContain(':page-sizes="[10, 20, 50]"')
      }
    }
  })
})
