import { onBeforeUnmount, ref, watch } from 'vue'

/**
 * 表格横向滚到边界时，给右（或左）边缘挂一道渐隐，提示「还有列」。
 *
 * el-table 的横向滚动条藏在 `.el-table__body-wrapper > .el-scrollbar__wrap`，
 * 外层容器量不出溢出，所以要钻进去看 scrollWidth，再监听它的 scroll。
 *
 * 用法：
 * ```ts
 * const { wrap, canLeft, canRight } = useXScrollFade()
 * ```
 * ```html
 * <div class="table-wrap xfade" ref="wrap" :class="{ 'can-left': canLeft, 'can-right': canRight }">
 *   <el-table :data="rows" scrollbar-always-on>…</el-table>
 * </div>
 * ```
 */
export function useXScrollFade() {
  const wrap = ref<HTMLElement | null>(null)
  const canLeft = ref(false)
  const canRight = ref(false)
  let scroller: HTMLElement | null = null
  let observedInner: HTMLElement | null = null
  let observer: ResizeObserver | null = null
  let mut: MutationObserver | null = null

  function update() {
    const el = scroller
    if (!el) {
      canLeft.value = false
      canRight.value = false
      return
    }
    canLeft.value = el.scrollLeft > 1
    // 留 1px 容差：小数像素宽度会让「滚到底」永远差一点
    canRight.value = el.scrollLeft + el.clientWidth < el.scrollWidth - 1
  }

  /** 列宽跟着数据变，el-table 内部的 table 节点也可能被整块换掉，每次都比一下 */
  function ensureInner() {
    const inner = (wrap.value?.querySelector('.el-table__body') as HTMLElement | null) ?? null
    if (inner === observedInner) return
    if (observedInner) observer?.unobserve(observedInner)
    observedInner = inner
    if (inner) observer?.observe(inner)
  }

  function detach() {
    scroller?.removeEventListener('scroll', update)
    observer?.disconnect()
    mut?.disconnect()
    observer = null
    mut = null
    scroller = null
    observedInner = null
    canLeft.value = false
    canRight.value = false
  }

  function attach(el: HTMLElement) {
    detach()
    scroller = (el.querySelector('.el-scrollbar__wrap') as HTMLElement | null) ?? null
    if (scroller) scroller.addEventListener('scroll', update, { passive: true })
    if (typeof ResizeObserver !== 'undefined') {
      observer = new ResizeObserver(() => {
        ensureInner()
        update()
      })
      observer.observe(el)
    }
    // 表格是数据回来才长出宽度的，外层容器尺寸不变 → ResizeObserver 不响，
    // 只能靠 DOM 变化补一拍
    if (typeof MutationObserver !== 'undefined') {
      mut = new MutationObserver(() => {
        ensureInner()
        update()
      })
      // el-table 给列写的是 inline style：光看 childList 会漏掉「列宽刚定下来」那一拍
      mut.observe(el, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['style', 'class'],
      })
    }
    ensureInner()
    update()
    // 首帧布局还没收尾，宽度可能是 0 或旧值，等两帧再量一次
    if (typeof requestAnimationFrame !== 'undefined') {
      requestAnimationFrame(() => requestAnimationFrame(update))
    }
  }

  // 表格常挂在 v-if 分支里：挂载那一刻 ref 还是 null，得等它真正出现再绑
  watch(
    wrap,
    (el) => {
      if (el) attach(el)
      else detach()
    },
    { flush: 'post' },
  )

  onBeforeUnmount(detach)

  return { wrap, canLeft, canRight, update }
}