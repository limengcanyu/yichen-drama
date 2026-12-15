import { onBeforeUnmount, onMounted, ref } from 'vue'

/**
 * 把容器高度对齐到「表头 + 整数行」。
 *
 * 不对齐时可用高度除以行高总有余数，表格底部会露出半行——
 * 看起来就像被下面的分页条盖住了（订单与流水、播放明细都踩过）。
 * 余数宁可留成表格下方的空白，也不要露半行。
 */
export function alignToRows(raw: number, headHeight: number, rowHeight: number): number {
  if (raw <= 0 || headHeight <= 0 || rowHeight <= 0) return raw
  const usable = raw - headHeight
  if (usable < rowHeight) return raw
  const rows = Math.floor(usable / rowHeight)
  return headHeight + rows * rowHeight
}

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
  let mutation: MutationObserver | null = null
  let timers: number[] = []

  /** 表头与首行的高度；没有数据时首行量不到，返回 0 表示这轮不对齐 */
  function headAndRow(): { head: number; row: number } {
    const el = wrap.value
    if (!el) return { head: 0, row: 0 }
    const head = el.querySelector('.el-table__header-wrapper') as HTMLElement | null
    const row = el.querySelector('.el-table__body-wrapper tbody tr') as HTMLElement | null
    return { head: head?.offsetHeight ?? 0, row: row?.offsetHeight ?? 0 }
  }

  function measure() {
    const el = wrap.value
    if (!el) return
    const next = el.clientHeight
    // 标签页切走时容器会被 display:none，clientHeight 归 0，此时保留上一轮高度
    if (next <= 0) return
    const { head, row } = headAndRow()
    height.value = alignToRows(next, head, row)
  }

  function schedule() {
    timers.push(window.setTimeout(measure, 60))
    if (timers.length > 40) timers = timers.slice(-10)
  }

  onMounted(() => {
    measure()
    if (!wrap.value || typeof ResizeObserver === 'undefined') return
    observer = new ResizeObserver(measure)
    observer.observe(wrap.value)
    // 分页条、筛选行都是表格的兄弟节点：它们出现或换行会把容器压矮，
    // 只观察容器本身会漏掉这一拍，表格就按旧高度压到分页条上面（播放明细踩过）
    if (wrap.value.parentElement) observer.observe(wrap.value.parentElement)
    // 行高与首行都要等数据渲染完才量得到，行一变就重新对齐
    if (typeof MutationObserver !== 'undefined') {
      mutation = new MutationObserver(schedule)
      mutation.observe(wrap.value, { childList: true, subtree: true })
    }
    // 挂载那一帧兄弟节点可能还没排版，补量两次收敛
    timers.push(window.setTimeout(measure, 0), window.setTimeout(measure, 120))
  })

  onBeforeUnmount(() => {
    observer?.disconnect()
    observer = null
    mutation?.disconnect()
    mutation = null
    timers.forEach((id) => clearTimeout(id))
    timers = []
  })

  return { wrap, height }
}