import { normalizeKeyword } from '../composables/useSearch'

/** 与设计稿 P9-06 对齐：一行 chips 放得下 8 个 */
export const SEARCH_HISTORY_LIMIT = 8
export const SEARCH_HISTORY_KEY = 'yc.searchHistory'

/**
 * 读取历史。本地存储可能被手动改坏（坏 JSON、不是数组、混进数字），
 * 任何异常都退化成空历史——搜索页不能因为一个历史列表白屏。
 */
export function readSearchHistory(): string[] {
  try {
    const raw = localStorage.getItem(SEARCH_HISTORY_KEY)
    if (!raw) return []
    const parsed: unknown = JSON.parse(raw)
    if (!Array.isArray(parsed)) return []
    return parsed
      .filter((item): item is string => typeof item === 'string' && item.trim() !== '')
      .slice(0, SEARCH_HISTORY_LIMIT)
  } catch {
    return []
  }
}

/**
 * 记一条搜索词：清洗后用「提到最前」的方式去重，超出上限截断。
 * 返回写入后的完整列表，调用方直接拿来渲染，不用再读一次。
 */
export function pushSearchHistory(raw: string, current?: string[]): string[] {
  const keyword = normalizeKeyword(raw)
  if (!keyword) return current ?? readSearchHistory()
  const base = current ?? readSearchHistory()
  const next = [keyword, ...base.filter((item) => item !== keyword)].slice(0, SEARCH_HISTORY_LIMIT)
  try {
    localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(next))
  } catch {
    // 存储满或被禁用时保持内存可用，不抛到页面上
  }
  return next
}

export function clearSearchHistory(): void {
  try {
    localStorage.removeItem(SEARCH_HISTORY_KEY)
  } catch {
    // 同上：清不掉也不该影响页面
  }
}