import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'

import { alignToRows, useTableFill } from '../useTableFill'

/**
 * 表格填充高度守卫（P13-06）。
 *
 * el-table 必须拿到像素高度才会切「表头固定 + body 内滚」，这里的量高逻辑一旦坏掉，
 * 页面不会报错，只会悄悄退回整页滚动。盯住三件事：量到值、隐藏时不清零、卸载时断开监听。
 */
type Api = ReturnType<typeof useTableFill>

function mountUse() {
  let api!: Api
  const Comp = defineComponent({
    setup() {
      api = useTableFill()
      return () => h('div', { ref: api.wrap })
    },
  })
  const wrapper = mount(Comp, { attachTo: document.body })
  return { api, wrapper }
}

const tick = () => new Promise((r) => setTimeout(r, 0))

describe('useTableFill', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('初值是 0，没有 ResizeObserver 时安静降级', async () => {
    vi.stubGlobal('ResizeObserver', undefined)
    const { api } = mountUse()
    await tick()
    expect(api.height.value).toBe(0)
  })

  it('量到容器高度', async () => {
    const cbs: Array<() => void> = []
    const disconnect = vi.fn()
    vi.stubGlobal(
      'ResizeObserver',
      class {
        constructor(cb: () => void) {
          cbs.push(cb)
        }
        observe() {}
        disconnect() {
          disconnect()
        }
      },
    )
    const { api } = mountUse()
    await tick()
    Object.defineProperty(api.wrap.value as HTMLElement, 'clientHeight', { value: 480, configurable: true })
    cbs.forEach((cb) => cb())
    expect(api.height.value).toBe(480)
  })

  it('容器被隐藏（高度 0）时保留上一轮高度', async () => {
    const cbs: Array<() => void> = []
    vi.stubGlobal(
      'ResizeObserver',
      class {
        constructor(cb: () => void) {
          cbs.push(cb)
        }
        observe() {}
        disconnect() {}
      },
    )
    const { api } = mountUse()
    await tick()
    const el = api.wrap.value as HTMLElement
    Object.defineProperty(el, 'clientHeight', { value: 360, configurable: true })
    cbs.forEach((cb) => cb())
    expect(api.height.value).toBe(360)

    Object.defineProperty(el, 'clientHeight', { value: 0, configurable: true })
    cbs.forEach((cb) => cb())
    expect(api.height.value).toBe(360)
  })

  it('卸载时断开监听', async () => {
    const disconnect = vi.fn()
    vi.stubGlobal(
      'ResizeObserver',
      class {
        observe() {}
        disconnect() {
          disconnect()
        }
      },
    )
    const { wrapper } = mountUse()
    await tick()
    wrapper.unmount()
    expect(disconnect).toHaveBeenCalled()
  })
})

describe('alignToRows', () => {
  it('把余数削掉，只留整行', () => {
    // 可用 366，行高 50 —— 7 行 350，剩下 16 留成空白
    expect(alignToRows(409, 43, 50)).toBe(393)
  })

  it('刚好整除时原样返回', () => {
    expect(alignToRows(443, 43, 50)).toBe(443)
  })

  it('量不到表头或行高时不动高度', () => {
    expect(alignToRows(409, 0, 50)).toBe(409)
    expect(alignToRows(409, 43, 0)).toBe(409)
    expect(alignToRows(0, 43, 50)).toBe(0)
  })

  it('连一行都放不下时不强缩', () => {
    expect(alignToRows(60, 43, 50)).toBe(60)
  })
})
