import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'
import { normalizeKeyword, useSearch } from './useSearch'
import type { DramaBrief, PageResult } from '../api/types'

function brief(id: number, title: string): DramaBrief {
  return { id, title, slug: `demo-${id}`, subtitle: '', coverUrl: '', totalEpisodes: 1, heat: 0 }
}

function result(list: DramaBrief[], total: number, page = 1): PageResult<DramaBrief> {
  return { list, total, page, size: 12 }
}

function setup(impl?: (kw: string, page: number) => Promise<PageResult<DramaBrief>>) {
  const search = vi.fn(
    impl ?? (async (kw: string) => result([brief(1, kw)], 1))
  )
  const state = useSearch({ search, debounceMs: 300 })
  return { state, search }
}

describe('normalizeKeyword', () => {
  it('压空白、去首尾', () => {
    expect(normalizeKeyword('  隐婚   总裁  ')).toBe('隐婚 总裁')
  })

  it('超长截断到 30 字', () => {
    expect(normalizeKeyword('剧'.repeat(50))).toHaveLength(30)
  })

  it('纯空白视为空', () => {
    expect(normalizeKeyword('   ')).toBe('')
  })
})

describe('useSearch', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('空关键词不发请求', async () => {
    const { state, search } = setup()
    await state.submit()
    expect(search).not.toHaveBeenCalled()
    expect(state.searched.value).toBe(false)
  })

  it('连打三个字只发一次请求（防抖）', async () => {
    const { state, search } = setup()
    state.keyword.value = '隐'
    state.onInput()
    state.keyword.value = '隐婚'
    state.onInput()
    state.keyword.value = '隐婚总'
    state.onInput()

    await vi.advanceTimersByTimeAsync(299)
    expect(search).not.toHaveBeenCalled()

    await vi.advanceTimersByTimeAsync(1)
    expect(search).toHaveBeenCalledTimes(1)
    expect(search).toHaveBeenCalledWith('隐婚总', 1, 12)
  })

  it('回车跳过防抖立即搜', async () => {
    const { state, search } = setup()
    state.keyword.value = ' 隐婚 '
    await state.submit()
    expect(search).toHaveBeenCalledWith('隐婚', 1, 12)
    expect(state.results.value).toHaveLength(1)
    expect(state.searched.value).toBe(true)
  })

  it('慢请求的回包不会盖掉新结果', async () => {
    const resolvers: Array<(v: PageResult<DramaBrief>) => void> = []
    const { state, search } = setup(
      (_kw) =>
        new Promise<PageResult<DramaBrief>>((resolve) => {
          resolvers.push((v) => resolve(v))
        }) as Promise<PageResult<DramaBrief>>
    )

    state.keyword.value = '旧词'
    const first = state.submit()
    state.keyword.value = '新词'
    const second = state.submit()
    expect(search).toHaveBeenCalledTimes(2)

    // 新词先回
    resolvers[1](result([brief(2, '新词结果')], 1))
    await second
    // 旧词后回，必须被丢弃
    resolvers[0](result([brief(1, '旧词结果')], 1))
    await first

    expect(state.results.value.map((d) => d.title)).toEqual(['新词结果'])
    expect(state.loading.value).toBe(false)
  })

  it('清空关键词回到初始态且丢弃在途请求', async () => {
    let resolveInFlight!: (v: PageResult<DramaBrief>) => void
    const { state } = setup(
      () =>
        new Promise<PageResult<DramaBrief>>((resolve) => {
          resolveInFlight = resolve
        })
    )

    state.keyword.value = '隐婚'
    const inflight = state.submit()
    state.clear()
    resolveInFlight(result([brief(1, '隐婚总裁请签字')], 1))
    await inflight

    expect(state.keyword.value).toBe('')
    expect(state.results.value).toEqual([])
    expect(state.searched.value).toBe(false)
    expect(state.loading.value).toBe(false)
  })

  it('分页追加而不是覆盖', async () => {
    const { state } = setup(async (kw, page) =>
      page === 1 ? result([brief(1, 'A')], 3, 1) : result([brief(2, 'B'), brief(3, 'C')], 3, 2)
    )
    state.keyword.value = '验证'
    await state.submit()
    expect(state.hasMore()).toBe(true)

    await state.more()
    expect(state.results.value.map((d) => d.title)).toEqual(['A', 'B', 'C'])
    expect(state.hasMore()).toBe(false)
  })

  it('失败给文案并清空结果', async () => {
    const { state } = setup(async () => {
      throw new Error('系统开小差了，请稍后再试')
    })
    state.keyword.value = '隐婚'
    await state.submit()
    expect(state.error.value).toBe('系统开小差了，请稍后再试')
    expect(state.results.value).toEqual([])
    expect(state.loading.value).toBe(false)
  })
})