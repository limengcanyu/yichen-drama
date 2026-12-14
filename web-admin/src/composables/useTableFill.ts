import { onBeforeUnmount, onMounted, ref } from 'vue'

/**
 * 让表格填满父容器剩下的高度（P13-06）。
 *
 * el-table 只有拿到具体像素高度才会切到「表头固定 + body 内部滚动」的布局，
 * 光靠 CSS `height: 100%` 不行，所以要实测容器高度并跟着 ResizeObserver 更新。
 *
 * 用法：
 * ```ts
 * const { wrap, height } = useTableFill()
 * ```
 * ```html
 * <div class="table-wrap" ref="wrap">
 *   <el-table :height="height">…</el-table>
 * </div>
 * ```
 * 容器需要是 flex 子项（`flex: 1; min-height: 0`），否则量到的高度会是内容高度。
 */
export function useTableFill() {
  const wrap = ref<HTMLElement | null>(null)
  const height = ref(0)
  let observer: ResizeObserver | null = null

  function measure() {
    const el = wrap.value
    if (!el) return
    const next = el.clientHeight
    // 标签页切走时容器会被 display:none，clientHeight 归 0，此时保留上一轮高度
    if (next > 0) height.value = next
  }

  onMounted(() => {
    measure()
    if (!wrap.value || typeof ResizeObserver === 'undefined') return
    observer = new ResizeObserver(measure)
    observer.observe(wrap.value)
  })

  onBeforeUnmount(() => {
    observer?.disconnect()
    observer = null
  })

  return { wrap, height }
}