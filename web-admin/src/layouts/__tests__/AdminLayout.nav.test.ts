import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { describe, expect, it } from 'vitest'

// jsdom 环境下 import.meta.url 不是 file: 协议，按包根目录定位
const layout = readFileSync(resolve(process.cwd(), 'src/layouts/AdminLayout.vue'), 'utf8')
const css = readFileSync(resolve(process.cwd(), 'src/styles/admin.css'), 'utf8')

/**
 * 侧栏导航守卫。
 *
 * 折叠与分组收起是纯交互状态，删掉 `:collapse` 绑定、把状态改回内存变量、
 * 或者把页面宽度改回定宽居中，构建和页面测试都不会报错，肉眼要发版后才发现。
 */
describe('后台侧栏导航', () => {
  it('侧栏宽度跟着折叠状态走，菜单同时进入 collapse 模式', () => {
    expect(layout).toContain("collapsed ? '64px' : '216px'")
    expect(layout).toContain(':collapse="collapsed"')
    expect(layout).toContain(':collapse-transition="false"')
  })

  it('折叠态与分组收起状态写进 localStorage', () => {
    expect(layout).toContain("'yc.admin.navCollapsed'")
    expect(layout).toContain("'yc.admin.navClosedGroups'")
    expect(layout).toContain('localStorage.setItem(NAV_COLLAPSE_KEY')
    expect(layout).toContain('localStorage.setItem(NAV_CLOSED_KEY')
  })

  it('分组标题是带 aria-expanded 的按钮，可点开点收', () => {
    expect(layout).toContain('class="group-head"')
    expect(layout).toContain(':aria-expanded="!isGroupClosed(group)"')
    expect(layout).toContain('@click="toggleGroup(group.key)"')
  })

  it('当前页所在分组不会被收起，高亮项始终可见', () => {
    expect(layout).toContain('function groupHasActive')
    expect(layout).toContain('function isGroupClosed')
    expect(layout).toContain('!groupHasActive(group)')
    expect(layout).toContain('v-show="!isGroupClosed(group)"')
  })

  it('折叠后仍有 tooltip 标题，图标不裸奔', () => {
    const collapsedBlock = layout.slice(layout.indexOf('<template v-if="collapsed">'))
    expect(collapsedBlock).toContain('<template #title>{{ item.label }}</template>')
  })

  it('壳层锁一屏高度，滚动只发生在 .page', () => {
    expect(layout).toContain('height: 100vh')
    expect(layout).toContain('overflow: hidden')
    const page = /\.page\s*\{([\s\S]*?)\}/.exec(css)?.[1] ?? ''
    expect(page).toContain('flex: 1')
    expect(page).toContain('min-height: 0')
    expect(page).toContain('overflow-y: auto')
  })

  it('页面容器不再定宽居中，避免宽屏下侧栏与表格之间出现大片留白', () => {
    const page = /\.page\s*\{([\s\S]*?)\}/.exec(css)?.[1] ?? ''
    expect(page).toContain('max-width: none')
    expect(page).not.toMatch(/max-width:\s*\d+px/)
    expect(css).toContain('--yc-page-pad: 8px')
  })
})