import { describe, expect, it, vi } from 'vitest'
import { useUnlock } from './useUnlock'
import type { UnlockResult } from '../api/types'

function result(overrides: Partial<UnlockResult> = {}): UnlockResult {
  return {
    dramaId: 9301,
    episodeId: 682,
    episodeNo: 2,
    unlocked: true,
    alreadyUnlocked: false,
    cost: 30,
    balance: 30,
    ...overrides
  }
}

function setup(impl?: () => Promise<UnlockResult>) {
  const unlock = vi.fn(impl ?? (async () => result()))
  const onLogin = vi.fn()
  const state = useUnlock({ unlock, onLogin })
  return { state, unlock, onLogin }
}

describe('useUnlock', () => {
  it('点解锁先弹确认，不发请求', () => {
    const { state, unlock } = setup()
    state.ask(30)

    expect(state.confirming.value).toBe(true)
    expect(state.price.value).toBe(30)
    expect(unlock).not.toHaveBeenCalled()
  })

  it('确认后扣币成功，关闭弹窗并刷新余额', async () => {
    const { state, unlock } = setup()
    state.ask(30)
    state.syncBalance(60)

    const ok = await state.confirm(9301, 2)
    expect(ok).toBe(true)
    expect(unlock).toHaveBeenCalledWith(9301, 2)
    expect(state.confirming.value).toBe(false)
    expect(state.balance.value).toBe(30)
    expect(state.hint.value).toBe('')
  })

  it('免费集或已解锁也按成功处理（后端回 alreadyUnlocked）', async () => {
    const { state } = setup(async () =>
      result({ alreadyUnlocked: true, cost: 0, balance: 60 })
    )
    state.ask(0)

    await expect(state.confirm(9301, 1)).resolves.toBe(true)
    expect(state.balance.value).toBe(60)
  })

  it('余额不足标记 insufficient，余额不变，弹窗留着让用户看提示', async () => {
    const { state } = setup(async () => {
      throw Object.assign(new Error('金币不足'), { code: 40001, httpStatus: 400 })
    })
    state.ask(30)
    state.syncBalance(10)

    const ok = await state.confirm(9301, 2)
    expect(ok).toBe(false)
    expect(state.insufficient.value).toBe(true)
    expect(state.hint.value).toContain('金币不足')
    expect(state.confirming.value).toBe(true)
    expect(state.balance.value).toBe(10)
  })

  it('其它错误透传后端文案', async () => {
    const { state } = setup(async () => {
      throw new Error('这一集还在转码，稍后再来')
    })
    state.ask(30)

    await state.confirm(9301, 2)
    expect(state.hint.value).toBe('这一集还在转码，稍后再来')
    expect(state.insufficient.value).toBe(false)
  })

  it('未登录（401）跳登录且不报错', async () => {
    const { state, onLogin } = setup(async () => {
      throw Object.assign(new Error('请先登录'), { code: 20001, httpStatus: 401 })
    })
    state.ask(30)

    await expect(state.confirm(9301, 2)).resolves.toBe(false)
    expect(onLogin).toHaveBeenCalledTimes(1)
    expect(state.confirming.value).toBe(false)
  })

  it('请求进行中重复确认只发一次', async () => {
    let release: (value: UnlockResult) => void = () => {}
    const { state, unlock } = setup(
      () => new Promise<UnlockResult>((resolve) => (release = resolve))
    )
    state.ask(30)

    const first = state.confirm(9301, 2)
    await expect(state.confirm(9301, 2)).resolves.toBe(false)
    release(result())
    await expect(first).resolves.toBe(true)
    expect(unlock).toHaveBeenCalledTimes(1)
  })

  it('取消不回退已扣的币，只是关弹窗并清提示', async () => {
    const { state } = setup()
    state.ask(30)
    state.hint.value = '金币不足，先去攒点金币再来'
    state.cancel()

    expect(state.confirming.value).toBe(false)
    expect(state.hint.value).toBe('')
  })

  it('请求进行中不允许取消', async () => {
    const { state } = setup(() => new Promise<UnlockResult>(() => {}))
    state.ask(30)
    void state.confirm(9301, 2)

    state.cancel()
    expect(state.confirming.value).toBe(true)
  })
})