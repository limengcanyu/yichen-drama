import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  SEARCH_HISTORY_KEY,
  SEARCH_HISTORY_LIMIT,
  clearSearchHistory,
  pushSearchHistory,
  readSearchHistory
} from './searchHistory'

function seed(value: unknown) {
  localStorage.setItem(SEARCH_HISTORY_KEY, typeof value === 'string' ? value : JSON.stringify(value))
}

describe('searchHistory 读取', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.restoreAllMocks()
  })

  it('没存过时返回空数组', () => {
    expect(readSearchHistory()).toEqual([])
  })

  it('坏 JSON 当空历史，不抛错', () => {
    seed('{not json')
    expect(readSearchHistory()).toEqual([])
  })

  it('不是数组当空历史', () => {
    seed({ keyword: '重生' })
    expect(readSearchHistory()).toEqual([])
  })

  it('混进非字符串的项被丢掉，保留字符串', () => {
    seed(['重生', 42, null, '', '   ', '闪婚'])
    expect(readSearchHistory()).toEqual(['重生', '闪婚'])
  })
})

describe('searchHistory 写入', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('最近搜的排在最前', () => {
    pushSearchHistory('重生')
    pushSearchHistory('闪婚')
    expect(readSearchHistory()).toEqual(['闪婚', '重生'])
  })

  it('同一个词再搜提到最前，不重复占位', () => {
    pushSearchHistory('重生')
    pushSearchHistory('闪婚')
    const next = pushSearchHistory('重生')
    expect(next).toEqual(['重生', '闪婚'])
    expect(readSearchHistory()).toEqual(['重生', '闪婚'])
  })

  it('超过上限只留最近 8 条', () => {
    for (let i = 1; i <= SEARCH_HISTORY_LIMIT + 3; i += 1) pushSearchHistory(`词${i}`)
    const list = readSearchHistory()
    expect(list).toHaveLength(SEARCH_HISTORY_LIMIT)
    expect(list[0]).toBe(`词${SEARCH_HISTORY_LIMIT + 3}`)
    expect(list).not.toContain('词1')
  })

  it('空白词不写，也不清掉已有历史', () => {
    pushSearchHistory('重生')
    expect(pushSearchHistory('   ')).toEqual(['重生'])
    expect(readSearchHistory()).toEqual(['重生'])
  })

  it('关键词先清洗再存：连续空格压成一个', () => {
    pushSearchHistory('  闪婚   老公  ')
    expect(readSearchHistory()).toEqual(['闪婚 老公'])
  })

  it('写入失败（存储满）不抛错，内存里仍返回新列表', () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('QuotaExceededError')
    })
    expect(pushSearchHistory('重生')).toEqual(['重生'])
  })
})

describe('searchHistory 清空', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('清空后读回空数组', () => {
    pushSearchHistory('重生')
    clearSearchHistory()
    expect(readSearchHistory()).toEqual([])
  })
})