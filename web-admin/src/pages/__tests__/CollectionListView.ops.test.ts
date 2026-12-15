import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

// jsdom 环境下 import.meta.url 不是 file: 协议，按包根目录定位
const src = readFileSync(resolve(process.cwd(), 'src/pages/CollectionListView.vue'), 'utf8')

/**
 * 专题列表操作列守卫。
 *
 * 「编辑」是主操作，「效果」只是看数据，两者原先都用默认蓝，一行里两个同色按钮，
 * 运营看不出哪个是入口。现在按剧集列表那套语义上色：编辑蓝、效果灰、上下架绿红、
 * 删除实心红。
 */
describe('专题列表操作列', () => {
  it('编辑是唯一的主色按钮', () => {
    expect(src).toMatch(/class="ops-btn"[\s\S]{0,200}编辑/)
    expect(src).toMatch(/ops-btn ops-btn--neutral[\s\S]{0,200}效果/)
    // 效果不能再出现裸的默认蓝
    expect(src).not.toMatch(/class="ops-btn"\s*@click="router\.push\(`\/collections\/\$\{row\.id\}\/insight`\)"/)
  })

  it('上下架与删除按语义上色', () => {
    expect(src).toContain('ops-btn ops-btn--ok') // 上架
    expect(src).toContain('ops-btn ops-btn--danger') // 下架
    expect(src).toContain('ops-btn ops-btn--danger-solid') // 删除
  })

  it('草稿行显示上架、上架行显示下架', () => {
    expect(src).toMatch(/v-if="row\.status === 0"/)
    expect(src).toMatch(/v-if="row\.status === 1"/)
    expect(src).toMatch(/:disabled="row\.dramaCount === 0"/)
    expect(src).toContain('空专题不能上架')
  })

  it('操作列宽度按四个按钮实测值收紧', () => {
    // 四个 48px 按钮 + 3×5px 间距 = 207，加左右内边距 24 → 236
    expect(src).toContain('label="操作" width="236" fixed="right" align="left"')
  })
})