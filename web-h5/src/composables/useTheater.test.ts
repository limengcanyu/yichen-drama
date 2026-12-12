import { describe, expect, it, vi } from 'vitest'
import { useTheater } from './useTheater'
import type { DramaBrief, TheaterResult, TheaterSection } from '../api/types'

function brief(id: number, title: string): DramaBrief {
  return { id, title, slug: `demo-${id}`, subtitle: '', coverUrl: '', totalEpisodes: 1, heat: 0 }
}

function section(id: number, name: string, count: number, total = count): TheaterSection {
  return {
    category: { id, name },
    total,
    dramas: Array.from({ length: count }, (_, i) => brief(id * 100 + i, `${name}${i + 1}`))
  }
}

function result(sections: TheaterSection[]): TheaterResult {
  return { perCategory: 6, sections }
}

function setup(impl?: () => Promise<TheaterResult>) {
  const fetch = vi.fn(impl ?? (async () => result([section(1, '逆袭', 2)])))
  const state = useTheater({ fetch, perCategory: 6 })
  return { state, fetch }
}

describe('useTheater', () => {
  it('首次加载写区块，perCategory 传给接口', async () => {
    const { state, fetch } = setup(async () => result([section(1, '逆袭', 2), section(2, '甜宠', 2)]))

    await state.load()

    expect(fetch).toHaveBeenCalledWith(6)
    expect(state.sections.value).toHaveLength(2)
    expect(state.sections.value[0].category.name).toBe('逆袭')
    expect(state.loaded.value).toBe(true)
    expect(state.loading.value).toBe(false)
  })

  it('失败给出提示且 loaded 保持 false（首次进入）', async () => {
    const { state } = setup(async () => {
      throw new Error('网络不给力')
    })

    await state.load()

    expect(state.error.value).toBe('网络不给力')
    expect(state.sections.value).toEqual([])
    expect(state.loaded.value).toBe(false)
    expect(state.loading.value).toBe(false)
  })

  it('已有数据时重试失败不清空列表，只提示错误', async () => {
    let fail = false
    const { state } = setup(async () => {
      if (fail) throw new Error('刷新失败')
      return result([section(1, '逆袭', 2)])
    })

    await state.load()
    fail = true
    await state.load()

    expect(state.error.value).toBe('刷新失败')
    expect(state.sections.value).toHaveLength(1)
    expect(state.loaded.value).toBe(true)
  })

  it('已有数据时重新加载不进入 loading（避免返回时闪骨架屏）', async () => {
    const { state } = setup(async () => result([section(1, '逆袭', 2)]))

    await state.load()
    const pending = state.load()
    expect(state.loading.value).toBe(false)
    await pending
  })

  it('空剧场是正常状态：loaded 为 true、无错误', async () => {
    const { state } = setup(async () => result([]))

    await state.load()

    expect(state.loaded.value).toBe(true)
    expect(state.sections.value).toEqual([])
    expect(state.error.value).toBe('')
  })

  it('dispose 后回来的响应不再写状态', async () => {
    const gate: { release?: () => void } = {}
    const { state } = setup(async () => {
      await new Promise<void>((resolve) => {
        gate.release = resolve
      })
      return result([section(1, '迟到的数据', 1)])
    })

    const pending = state.load()
    state.dispose()
    gate.release?.()
    await pending

    expect(state.sections.value).toEqual([])
  })
})