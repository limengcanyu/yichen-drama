import { describe, expect, it, vi } from 'vitest'
import { useRanking } from './useRanking'
import type { RankingItem, RankingsResult } from '../api/types'

function item(rank: number, title: string): RankingItem {
  return {
    rank,
    drama: { id: rank, title, slug: `demo-${rank}`, subtitle: '', coverUrl: '', totalEpisodes: 1, heat: 0 }
  }
}

function result(type: 'hot' | 'new', items: RankingItem[]): RankingsResult {
  return { type, title: type === 'hot' ? '热播榜' : '新剧榜', items }
}

function setup(impl?: (type: 'hot' | 'new') => Promise<RankingsResult>) {
  const fetch = vi.fn(impl ?? (async (type: 'hot' | 'new') => result(type, [item(1, '隐婚总裁请签字')])))
  const state = useRanking({ fetch, limit: 10 })
  return { state, fetch }
}

describe('useRanking', () => {
  it('首次加载写标题与列表，名次直接用后端返回值', async () => {
    const { state, fetch } = setup(async (type) => result(type, [item(1, '热剧A'), item(2, '热剧B')]))

    await state.load('hot')

    expect(fetch).toHaveBeenCalledWith('hot', 10)
    expect(state.title.value).toBe('热播榜')
    expect(state.items.value.map((i) => i.rank)).toEqual([1, 2])
    expect(state.loaded.value).toBe(true)
    expect(state.loading.value).toBe(false)
  })

  it('切到新剧榜会重新拉取并替换标题', async () => {
    const { state, fetch } = setup(async (type) => result(type, [item(1, type === 'new' ? '新剧X' : '热剧Y')]))

    await state.load('hot')
    await state.pick('new')

    expect(fetch).toHaveBeenCalledTimes(2)
    expect(state.type.value).toBe('new')
    expect(state.title.value).toBe('新剧榜')
    expect(state.items.value[0].drama.title).toBe('新剧X')
  })

  it('重复点当前 tab 不重复请求', async () => {
    const { state, fetch } = setup()

    await state.load('hot')
    await state.pick('hot')

    expect(fetch).toHaveBeenCalledTimes(1)
  })

  it('慢请求不会盖掉后点的结果', async () => {
    // 用对象承载回调：闭包内赋值不会被 TS 的控制流分析窄化成 null
    const gate: { release?: () => void } = {}
    const { state } = setup(async (type) => {
      if (type === 'hot') {
        await new Promise<void>((resolve) => {
          gate.release = resolve
        })
        return result('hot', [item(1, '旧的热榜')])
      }
      return result('new', [item(1, '新的新剧榜')])
    })

    const slow = state.load('hot')
    await state.load('new')
    gate.release?.()
    await slow

    expect(state.type.value).toBe('new')
    expect(state.items.value[0].drama.title).toBe('新的新剧榜')
  })

  it('失败给出提示并清空列表，loaded 保持 false', async () => {
    const { state } = setup(async () => {
      throw new Error('网络不给力')
    })

    await state.load('hot')

    expect(state.error.value).toBe('网络不给力')
    expect(state.items.value).toEqual([])
    expect(state.loaded.value).toBe(false)
  })

  it('榜单为空是正常状态：loaded 为 true、items 空、无错误', async () => {
    const { state } = setup(async (type) => result(type, []))

    await state.load('hot')

    expect(state.loaded.value).toBe(true)
    expect(state.items.value).toEqual([])
    expect(state.error.value).toBe('')
  })

  it('retry 沿用当前 tab', async () => {
    const { state, fetch } = setup(async (type) => result(type, [item(1, type === 'new' ? '新剧X' : '热剧Y')]))

    await state.load('new')
    await state.retry()

    expect(fetch).toHaveBeenLastCalledWith('new', 10)
  })
})