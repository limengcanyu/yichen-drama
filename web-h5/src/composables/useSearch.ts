import { getCurrentInstance, onBeforeUnmount, ref } from 'vue'
import type { PageResult } from '../api/types'
import type { DramaBrief } from '../api/types'

/** 与后端 ContentQueryService.MAX_KEYWORD_LENGTH 对齐 */
export const MAX_KEYWORD_LENGTH = 30

/**
 * 输入清洗：连续空白压成一个、去首尾、超长截断。
 * 截断而不是让用户看到报错——粘贴一长串时不至于卡住；后端仍会独立校验。
 */
export function normalizeKeyword(raw: string): string {
  return raw.replace(/\s+/g, ' ').trim().slice(0, MAX_KEYWORD_LENGTH)
}

export interface SearchDeps {
  search: (keyword: string, page: number, size: number) => Promise<PageResult<DramaBrief>>
  size?: number
  debounceMs?: number
  /** 一次新的搜索成功落地后回调（用于同步 URL query，便于返回时恢复） */
  onSettled?: (keyword: string) => void
}

function messageOf(error: unknown): string {
  const message = (error as { message?: unknown } | null)?.message
  return typeof message === 'string' && message.trim() ? message : '搜索失败，请稍后再试'
}

/**
 * 搜索状态机：防抖 → 请求 → 过期响应丢弃 → 追加分页。
 * 抽出来是为了能测「连打三个字只发一次」「慢请求不盖掉新结果」这些分支。
 */
export function useSearch(deps: SearchDeps) {
  const size = deps.size ?? 12
  const debounceMs = deps.debounceMs ?? 300

  const keyword = ref('')
  const results = ref<DramaBrief[]>([])
  const total = ref(0)
  const page = ref(0)
  const loading = ref(false)
  const error = ref('')
  /** 至少成功搜过一次，用于区分「还没搜」与「搜了没结果」 */
  const searched = ref(false)

  /** 请求序号：只有最新一次的回包能写状态 */
  let seq = 0
  let timer: ReturnType<typeof setTimeout> | null = null

  function cancelTimer() {
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
  }

  function resetState() {
    results.value = []
    total.value = 0
    page.value = 0
    searched.value = false
    error.value = ''
  }

  async function run(reset: boolean): Promise<void> {
    const kw = normalizeKeyword(keyword.value)
    if (!kw) {
      seq += 1
      loading.value = false
      resetState()
      return
    }

    const my = ++seq
    const target = reset ? 1 : page.value + 1
    loading.value = true
    error.value = ''
    try {
      const result = await deps.search(kw, target, size)
      if (my !== seq) return
      results.value = reset ? result.list : [...results.value, ...result.list]
      total.value = result.total
      page.value = target
      searched.value = true
      if (reset) deps.onSettled?.(kw)
    } catch (e) {
      if (my !== seq) return
      error.value = messageOf(e)
      if (reset) {
        results.value = []
        total.value = 0
        page.value = 0
      }
    } finally {
      if (my === seq) loading.value = false
    }
  }

  /** 输入变化：防抖重置到第一页 */
  function onInput(): void {
    cancelTimer()
    if (!normalizeKeyword(keyword.value)) {
      seq += 1
      loading.value = false
      resetState()
      return
    }
    timer = setTimeout(() => {
      timer = null
      void run(true)
    }, debounceMs)
  }

  /** 回车立即搜，跳过防抖 */
  function submit(): Promise<void> {
    cancelTimer()
    return run(true)
  }

  function more(): Promise<void> {
    if (loading.value) return Promise.resolve()
    return run(false)
  }

  function clear(): void {
    cancelTimer()
    keyword.value = ''
    seq += 1
    loading.value = false
    resetState()
  }

  function dispose(): void {
    cancelTimer()
    seq += 1
  }

  // 页面卸载时清掉未触发的防抖，避免请求打到已销毁的组件上；
  // 单测会在组件外直接调用本函数，那里没有实例可挂卸载钩子
  if (getCurrentInstance()) onBeforeUnmount(cancelTimer)

  return {
    keyword,
    results,
    total,
    page,
    size,
    loading,
    error,
    searched,
    hasMore: () => results.value.length < total.value,
    onInput,
    submit,
    more,
    clear,
    dispose
  }
}