import { describe, expect, it, vi } from 'vitest'
import { useFavoriteToggle } from './useFavoriteToggle'

function setup(result: 'ok' | 'fail' = 'ok') {
  const toggle = vi.fn(async (_dramaId: number, favorite: boolean) => {
    if (result === 'fail') throw new Error('追剧已达 500 部，清理一些再加吧')
    return { favorited: favorite, total: favorite ? 1 : 0 }
  })
  const requireLogin = vi.fn()
  const state = useFavoriteToggle(false, {
    toggle,
    isLoggedIn: () => true,
    requireLogin
  })
  return { state, toggle, requireLogin }
}

describe('useFavoriteToggle', () => {
  it('点击后立刻翻转，不等网络（乐观更新）', async () => {
    const { state, toggle } = setup()
    const request = state.toggle(9301)
    expect(state.favorited.value).toBe(true)

    await request
    expect(toggle).toHaveBeenCalledWith(9301, true)
    expect(state.favorited.value).toBe(true)
    expect(state.total.value).toBe(1)
  })

  it('取消追剧同样乐观翻转', async () => {
    const { state } = setup()
    state.sync(true)

    await state.toggle(9301)
    expect(state.favorited.value).toBe(false)
    expect(state.total.value).toBe(0)
  })

  it('以后端返回为准（后端纠偏时不和库对不上）', async () => {
    const toggle = vi.fn(async () => ({ favorited: false, total: 7 }))
    const state = useFavoriteToggle(false, { toggle, isLoggedIn: () => true, requireLogin: vi.fn() })

    await state.toggle(9301)
    expect(state.favorited.value).toBe(false)
    expect(state.total.value).toBe(7)
  })

  it('失败回滚状态并给出后端文案', async () => {
    const { state } = setup('fail')

    await state.toggle(9301)
    expect(state.favorited.value).toBe(false)
    expect(state.hint.value).toBe('追剧已达 500 部，清理一些再加吧')
  })

  it('错误没有 message 时用兜底文案', async () => {
    const toggle = vi.fn(async () => {
      throw {}
    })
    const state = useFavoriteToggle(false, { toggle, isLoggedIn: () => true, requireLogin: vi.fn() })

    await state.toggle(9301)
    expect(state.hint.value).toBe('操作失败，请重试')
  })

  it('未登录只跳登录，不发请求、不改状态', async () => {
    const toggle = vi.fn()
    const requireLogin = vi.fn()
    const state = useFavoriteToggle(false, { toggle, isLoggedIn: () => false, requireLogin })

    await state.toggle(9301)
    expect(requireLogin).toHaveBeenCalledTimes(1)
    expect(toggle).not.toHaveBeenCalled()
    expect(state.favorited.value).toBe(false)
  })

  it('请求进行中再点被忽略（防连点）', async () => {
    let release: (v: { favorited: boolean; total: number }) => void = () => {}
    const pending = new Promise<{ favorited: boolean; total: number }>((resolve) => {
      release = resolve
    })
    const toggle = vi.fn(() => pending)
    const state = useFavoriteToggle(false, { toggle, isLoggedIn: () => true, requireLogin: vi.fn() })

    const first = state.toggle(9301)
    await state.toggle(9301)
    expect(toggle).toHaveBeenCalledTimes(1)

    release({ favorited: true, total: 3 })
    await first
    expect(state.pending.value).toBe(false)
  })

  it('请求进行中 sync 不覆盖乐观状态', async () => {
    let release: (v: { favorited: boolean; total: number }) => void = () => {}
    const toggle = vi.fn(
      () =>
        new Promise<{ favorited: boolean; total: number }>((resolve) => {
          release = resolve
        })
    )
    const state = useFavoriteToggle(false, { toggle, isLoggedIn: () => true, requireLogin: vi.fn() })

    const request = state.toggle(9301)
    state.sync(false) // 详情接口这时才回来
    expect(state.favorited.value).toBe(true)

    release({ favorited: true, total: 1 })
    await request
  })

  it('clearHint 清掉提示', async () => {
    const { state } = setup('fail')
    await state.toggle(9301)
    expect(state.hint.value).not.toBe('')

    state.clearHint()
    expect(state.hint.value).toBe('')
  })
})