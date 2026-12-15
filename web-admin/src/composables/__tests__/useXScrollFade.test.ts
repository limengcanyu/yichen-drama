import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h } from 'vue'

import { useXScrollFade } from '../useXScrollFade'

/**
 * 表格横向溢出渐隐（P13-08 补记）。
 *
 * 渐隐只在「真能横滑」时出现，判错的两种代价都不小：该出现没出现，用户以为最后一列就是全部；
 * 不该出现却出现，表格右缘多一条灰印子，看着像脏了。
 */
type Api = ReturnType<typeof useXScrollFade>

function stubScroll(el: HTMLElement, scrollWidth: number, clientWidth: number) {
  Object.defineProperty(el, 'scrollWidth', { value: scrollWidth, configurable: true })
  Object.defineProperty(el, 'clientWidth', { value: clientWidth, configurable: true })
}

function mountUse(withScroller = true) {
  let api!: Api
  const Comp = defineComponent({
    setup() {
      api = useXScrollFade()
      return () =>
        h('div', { ref: api.wrap, class: 'table-wrap' }, [
          withScroller ? h('div', { class: 'el-scrollbar__wrap' }) : null,
        ])
    },
  })
  const wrapper = mount(Comp, { attachTo: document.body })
  return { api, wrapper }
}

const tick = () => new Promise((r) => setTimeout(r, 0))

describe('useXScrollFade', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('装得下时不亮渐隐', async () => {
    const { api } = mountUse()
    await tick()
    const scroller = document.querySelector('.el-scrollbar__wrap') as HTMLElement
    stubScroll(scroller, 600, 600)
    api.update()

    expect(api.canLeft.value).toBe(false)
    expect(api.canRight.value).toBe(false)
  })

  it('右侧溢出：只亮右缘', async () => {
    const { api } = mountUse()
    await tick()
    const scroller = document.querySelector('.el-scrollbar__wrap') as HTMLElement
    stubScroll(scroller, 880, 622)
    api.update()

    expect(api.canRight.value).toBe(true)
    expect(api.canLeft.value).toBe(false)
  })

  it('滚到最右：右缘收起、左缘亮起', async () => {
    const { api } = mountUse()
    await tick()
    const scroller = document.querySelector('.el-scrollbar__wrap') as HTMLElement
    stubScroll(scroller, 880, 622)
    scroller.scrollLeft = 258
    api.update()

    expect(api.canRight.value).toBe(false)
    expect(api.canLeft.value).toBe(true)
  })

  it('表格里没有滚动容器时安静降级，不报错', async () => {
    const { api } = mountUse(false)
    await tick()
    api.update()

    expect(api.canLeft.value).toBe(false)
    expect(api.canRight.value).toBe(false)
  })
})