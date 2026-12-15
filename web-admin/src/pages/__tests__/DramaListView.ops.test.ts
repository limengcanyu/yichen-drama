import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

// jsdom 环境下 import.meta.url 不是 file: 协议，按包根目录定位
const src = readFileSync(resolve(process.cwd(), 'src/pages/DramaListView.vue'), 'utf8')

/**
 * 剧集列表操作列守卫（P13-06）。
 *
 * 四个动作平铺成按钮，不再收进「更多」下拉：少一次点击，也避免上架、删除这种
 * 不可逆动作藏在二级菜单里被误点。这里盯住「平铺、四种状态色、条件显隐」。
 */
describe('剧集列表操作列', () => {
  it('四个动作平铺，不再用下拉菜单', () => {
    expect(src).not.toContain('el-dropdown')
    expect(src).not.toContain('onCommand')
    for (const text of ['编辑', '查看数据', '上架', '下架', '删除']) {
      expect(src).toContain(text)
    }
  })

  it('按行状态与权限决定显示哪些动作', () => {
    // 上架 / 下架互斥，删除只在具备 CONTENT_DELETE 且非上线时出现
    expect(src).toMatch(/v-if="canPublish\(row\.status\)"/)
    expect(src).toMatch(/v-if="canOffline\(row\.status\)"/)
    expect(src).toMatch(/v-if="canDelete && row\.status !== 1"/)
    expect(src).toContain("can(auth.user?.capabilities, 'CONTENT_DELETE')")
    // 草稿还没上线，没有播放数据可看；按钮留槽位但不显示，避免整行按钮左右跳
    expect(src).toMatch(/is-slot-empty': row\.status === 0[\s\S]{0,180}查看数据/)
    expect(src).toMatch(/:disabled="row\.status === 0"[\s\S]{0,120}查看数据/)
  })

  it('按钮按语义上色，删除是实心红', () => {
    expect(src).toContain('ops-btn ops-btn--neutral') // 查看数据
    expect(src).toContain('ops-btn ops-btn--ok') // 上架
    expect(src).toContain('ops-btn ops-btn--danger') // 下架
    expect(src).toContain('ops-btn ops-btn--danger-solid') // 删除
  })

  it('操作列左对齐，按钮组不随行伸缩左右摇摆', () => {
    // 260 是实测宽度：草稿行四个按钮 216px + 间距 15px，244 会把「删除」挤到第二行
    expect(src).toContain('label="操作" width="260" fixed="right" align="left"')
  })

  it('上架禁用时说清原因', () => {
    expect(src).toContain('还没有转码完成的分集，不能上架')
    expect(src).toMatch(/:disabled="row\.readyEpisodes === 0"/)
  })
})