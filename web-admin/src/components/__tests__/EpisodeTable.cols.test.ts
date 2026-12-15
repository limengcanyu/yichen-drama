import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

const src = readFileSync(resolve(process.cwd(), 'src/components/EpisodeTable.vue'), 'utf8')

/** 884 宽、侧栏展开时：内容区 668，减去卡片左右内边距 36，剩 632 给表格。 */
const AVAILABLE = 632

function columnWidths(): number[] {
  // (?<!min-) 是必须的：min-width 里也含 "width=\"N\""，不去掉会把标题列算两遍
  const widths = [...src.matchAll(/(?<!min-)width="(\d+)"/g)].map((m) => Number(m[1]))
  const minWidths = [...src.matchAll(/min-width="(\d+)"/g)].map((m) => Number(m[1]))
  return [...widths, ...minWidths]
}

/**
 * 分集表列宽守卫。
 *
 * 六列原先是 56 + 120 + 76 + 76 + 96 + 216 = 640，比可用宽多 8px——
 * 固定的「操作」列压住「免费」和「状态」，30 金币只剩一个「30」。
 * 现在收到 580，并让横向滚动条常显，超窄屏也不会静默截断。
 */
describe('分集表列宽', () => {
  it('六列合计不超过可用宽', () => {
    const total = columnWidths().reduce((a, b) => a + b, 0)
    expect(total).toBeLessThanOrEqual(AVAILABLE)
    // 也别收得太狠：标题列是 min-width，太窄剧名会两行
    expect(total).toBeGreaterThanOrEqual(520)
  })

  it('操作列固定在右侧，滚动条常显', () => {
    expect(src).toMatch(/label="操作"[^>]*fixed="right"/)
    expect(src).toContain('scrollbar-always-on')
  })

  it('免费列写明单位，不是裸数字', () => {
    expect(src).toContain('{{ row.coinPrice }} 金币')
  })
})