import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createCollectionShowWatcher } from './collectionExposure'

vi.mock('../api/events', () => ({ trackEvent: vi.fn() }))

const eventsApi = await import('../api/events')
const trackMock = vi.mocked(eventsApi.trackEvent)

/** 够用的假 IntersectionObserver：手动喂 entry，观察 observe/disconnect 的调用 */
class FakeIO {
  static last: FakeIO
  callback: IntersectionObserverCallback
  observed = new Set<Element>()
  unobserved: Element[] = []
  disconnected = false

  constructor(callback: IntersectionObserverCallback) {
    this.callback = callback
    FakeIO.last = this
  }

  observe(el: Element) {
    this.observed.add(el)
  }

  unobserve(el: Element) {
    this.observed.delete(el)
    this.unobserved.push(el)
  }

  disconnect() {
    this.disconnected = true
    this.observed.clear()
  }

  emit(el: Element, ratio: number) {
    this.callback(
      [{ target: el, intersectionRatio: ratio, isIntersecting: ratio > 0 } as IntersectionObserverEntry],
      this as unknown as IntersectionObserver
    )
  }
}

function element(): HTMLElement {
  const el = document.createElement('button')
  document.body.append(el)
  return el
}

describe('专题曝光 watcher', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    sessionStorage.clear()
    trackMock.mockReset()
    vi.stubGlobal('IntersectionObserver', FakeIO)
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('露出不足一半不计曝光，也不开始计时', () => {
    const w = createCollectionShowWatcher('home')
    const el = element()
    w.observe(el, 9401)

    FakeIO.last.emit(el, 0.3)
    vi.advanceTimersByTime(3000)

    expect(trackMock).not.toHaveBeenCalled()
  })

  it('过半可见且停留满 1 秒才上报一次，报完不再观察这张卡', () => {
    const w = createCollectionShowWatcher('home')
    const el = element()
    w.observe(el, 9401)

    FakeIO.last.emit(el, 0.8)
    vi.advanceTimersByTime(999)
    expect(trackMock).not.toHaveBeenCalled()

    vi.advanceTimersByTime(1)
    expect(trackMock).toHaveBeenCalledTimes(1)
    expect(trackMock).toHaveBeenCalledWith('collection_show', { collectionId: 9401, page: 'home' })
    expect(FakeIO.last.unobserved).toContain(el)
  })

  it('1 秒内滑走就取消，之后再露出来重新计时', () => {
    const w = createCollectionShowWatcher('theater')
    const el = element()
    w.observe(el, 9402)

    FakeIO.last.emit(el, 0.9)
    vi.advanceTimersByTime(600)
    FakeIO.last.emit(el, 0)
    vi.advanceTimersByTime(2000)
    expect(trackMock).not.toHaveBeenCalled()

    FakeIO.last.emit(el, 0.9)
    vi.advanceTimersByTime(1000)
    expect(trackMock).toHaveBeenCalledWith('collection_show', { collectionId: 9402, page: 'theater' })
  })

  it('同会话同一专题只报一次，另一张卡照常报', () => {
    const w = createCollectionShowWatcher('home')
    const first = element()
    const second = element()
    w.observe(first, 9401)
    w.observe(second, 9402)

    FakeIO.last.emit(first, 1)
    vi.advanceTimersByTime(1000)
    FakeIO.last.emit(second, 1)
    vi.advanceTimersByTime(1000)
    expect(trackMock).toHaveBeenCalledTimes(2)

    // 重新观察同一个专题（例如从剧场回首页），sessionStorage 里已经有了
    const again = element()
    w.observe(again, 9401)
    FakeIO.last.emit(again, 1)
    vi.advanceTimersByTime(1000)
    expect(trackMock).toHaveBeenCalledTimes(2)
  })

  it('没有 IntersectionObserver 时不上报也不抛错', () => {
    vi.stubGlobal('IntersectionObserver', undefined)
    const w = createCollectionShowWatcher('home')

    expect(() => w.observe(element(), 9401)).not.toThrow()
    expect(() => w.disconnect()).not.toThrow()
    expect(trackMock).not.toHaveBeenCalled()
  })

  it('disconnect 清掉未到点的计时器', () => {
    const w = createCollectionShowWatcher('home')
    const el = element()
    w.observe(el, 9401)
    FakeIO.last.emit(el, 0.7)

    w.disconnect()
    vi.advanceTimersByTime(5000)

    expect(trackMock).not.toHaveBeenCalled()
    expect(FakeIO.last.disconnected).toBe(true)
  })
})