import { ref } from 'vue'
import type { RankingItem, RankingsResult } from '../api/types'

export type RankingKind = 'hot' | 'new'

export interface RankingDeps {
  fetch: (type: RankingKind, limit: number) => Promise<RankingsResult>
  limit?: number
}

function messageOf(error: unknown): string {
  const message = (error as { message?: unknown } | null)?.message
  return typeof message === 'string' && message.trim() ? message : '榜单加载失败，请稍后再试'
}

/**
 * 榜单状态机：切 tab 拉一次、过期响应丢弃、保留标题（后端给的中文标题）。
 * 抽出来是为了能测「连点两个 tab 只有最后一次落地」这种竞态。
 */
export function useRanking(deps: RankingDeps) {
  const limit = deps.limit ?? 10

  const type = ref<RankingKind>('hot')
  const title = ref('')
  const items = ref<RankingItem[]>([])
  const loading = ref(false)
  const error = ref('')
  /** 至少成功拉过一次，用于区分「还没加载」与「榜单为空」 */
  const loaded = ref(false)

  /** 请求序号：只有最新一次的回包能写状态 */
  let seq = 0

  async function load(next: RankingKind = type.value): Promise<void> {
    type.value = next
    const my = ++seq
    loading.value = true
    error.value = ''
    try {
      const result = await deps.fetch(next, limit)
      if (my !== seq) return
      title.value = result.title
      items.value = result.items
      loaded.value = true
    } catch (e) {
      if (my !== seq) return
      error.value = messageOf(e)
      items.value = []
      title.value = ''
      loaded.value = false
    } finally {
      if (my === seq) loading.value = false
    }
  }

  /** 点的就是当前 tab 时不重复请求（用户连点两下的常见误触） */
  function pick(next: RankingKind): Promise<void> {
    if (next === type.value && (loaded.value || loading.value)) return Promise.resolve()
    return load(next)
  }

  function retry(): Promise<void> {
    return load(type.value)
  }

  function dispose(): void {
    seq += 1
  }

  return { type, title, items, loading, error, loaded, limit, load, pick, retry, dispose }
}