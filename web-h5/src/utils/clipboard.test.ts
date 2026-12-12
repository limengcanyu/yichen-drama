import { afterEach, describe, expect, it, vi } from 'vitest'
import { copyText } from './clipboard'

const original = navigator.clipboard

function stubClipboard(writeText: ((t: string) => Promise<void>) | undefined) {
  Object.defineProperty(navigator, 'clipboard', {
    value: writeText ? { writeText } : undefined,
    configurable: true
  })
}

describe('copyText', () => {
  afterEach(() => {
    Object.defineProperty(navigator, 'clipboard', {
      value: original,
      configurable: true
    })
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('CLIPBOARD API 成功时返回 true', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined)
    stubClipboard(writeText)

    await expect(copyText('https://x/1')).resolves.toBe(true)
    expect(writeText).toHaveBeenCalledWith('https://x/1')
  })

  it('API 抛错时走 textarea 兜底，并采用兜底结果', async () => {
    stubClipboard(vi.fn().mockRejectedValue(new Error('denied')))
    const exec = vi.fn().mockReturnValue(true)
    Object.defineProperty(document, 'execCommand', { value: exec, configurable: true })

    await expect(copyText('abc')).resolves.toBe(true)
    expect(exec).toHaveBeenCalledWith('copy')
    // 兜底用的临时节点要清掉
    expect(document.querySelectorAll('textarea').length).toBe(0)
  })

  it('两者都失败时返回 false', async () => {
    stubClipboard(vi.fn().mockRejectedValue(new Error('denied')))
    Object.defineProperty(document, 'execCommand', {
      value: vi.fn().mockReturnValue(false),
      configurable: true
    })

    await expect(copyText('abc')).resolves.toBe(false)
  })

  it('API 永挂起时超时兜底，不会一直等', async () => {
    stubClipboard(() => new Promise<void>(() => {}))
    Object.defineProperty(document, 'execCommand', {
      value: vi.fn().mockReturnValue(true),
      configurable: true
    })

    vi.useFakeTimers()
    const pending = copyText('abc')
    await vi.advanceTimersByTimeAsync(1200)

    await expect(pending).resolves.toBe(true)
  })
})