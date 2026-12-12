import { ref } from 'vue'
import type { TheaterResult, TheaterSection } from '../api/types'

export interface TheaterDeps {
  fetch: (perCategory: number) => Promise<TheaterResult>
  perCategory?: number
}

function messageOf(error: unknown): string {
  const message = (error as { message?: unknown } | null)?.message
  return typeof message === 'string' && message.trim() ? message : '剧场加载失败，请稍后再试'
}

/**
 * 剧场状态机：一次加载全部区块。
 * 抽出来是为了能测「已有数据时重复进入不闪白」「失败后重试」这些分支，页面只负责渲染。
 */
export function useTheater(deps: TheaterDeps) {
  const perCategory = deps.perCategory ?? 6

  const sections = ref<TheaterSection[]>([])
  const loading = ref(false)
  const error = ref('')
  /** 至少成功拉过一次：区分「还没加载」与「剧场为空」 */
  const loaded = ref(false)

  let seq = 0

  async function load(): Promise<void> {
    const my = ++seq
    // 已有内容时不显示骨架屏，避免从详情页返回时闪一下白
    if (!loaded.value) loading.value = true
    error.value = ''
    try {
      const result = await deps.fetch(perCategory)
      if (my !== seq) return
      sections.value = result.sections
      loaded.value = true
    } catch (e) {
      if (my !== seq) return
      error.value = messageOf(e)
      if (!sections.value.length) loaded.value = false
    } finally {
      if (my === seq) loading.value = false
    }
  }

  function dispose(): void {
    seq += 1
  }

  return { sections, loading, error, loaded, perCategory, load, dispose }
}