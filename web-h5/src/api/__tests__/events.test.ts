import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { trackEvent } from '../events'

const fetchMock = vi.fn()

function bodyOf(call: number) {
  return JSON.parse(String(fetchMock.mock.calls[call][1].body))
}

describe('trackEvent 埋点', () => {
  beforeEach(() => {
    localStorage.clear()
    fetchMock.mockReset()
    fetchMock.mockResolvedValue(new Response('{}', { status: 200 }))
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('POST 到 /api/v1/events 并带齐字段', () => {
    trackEvent('paywall_show', { dramaId: 9301, episodeNo: 2, page: 'play' })

    expect(fetchMock).toHaveBeenCalledTimes(1)
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('/api/v1/events')
    expect(init.method).toBe('POST')
    expect(init.keepalive).toBe(true)
    expect(bodyOf(0)).toEqual({
      name: 'paywall_show',
      collectionId: 0,
      dramaId: 9301,
      episodeNo: 2,
      page: 'play',
    })
  })

  it('缺省字段补 0 与空串，后端不必处理 null', () => {
    trackEvent('detail_view', { dramaId: 9301 })

    expect(bodyOf(0)).toEqual({ name: 'detail_view', collectionId: 0, dramaId: 9301, episodeNo: 0, page: '' })
  })

  it('专题事件带上 collectionId，剧维度留 0', () => {
    trackEvent('collection_show', { collectionId: 9401, page: 'home' })

    expect(bodyOf(0)).toEqual({
      name: 'collection_show',
      collectionId: 9401,
      dramaId: 0,
      episodeNo: 0,
      page: 'home',
    })
  })

  it('未登录不带 Authorization，登录后带 Bearer', () => {
    trackEvent('detail_view', { dramaId: 9301 })
    expect(fetchMock.mock.calls[0][1].headers.Authorization).toBeUndefined()

    localStorage.setItem('yc.access', 'tk-1')
    trackEvent('detail_view', { dramaId: 9301 })
    expect(fetchMock.mock.calls[1][1].headers.Authorization).toBe('Bearer tk-1')
  })

  it('page 截断到 32 字符，避免超长 URL 打成 400', () => {
    trackEvent('detail_view', { dramaId: 9301, page: 'x'.repeat(80) })

    expect(bodyOf(0).page).toHaveLength(32)
  })

  it('上报失败静默吞掉，不产生未处理拒绝', async () => {
    fetchMock.mockRejectedValue(new Error('offline'))

    expect(() => trackEvent('unlock_click', { dramaId: 9301, episodeNo: 2 })).not.toThrow()
    await Promise.resolve()
    await Promise.resolve()
  })

  it('本地存储不可用时也不影响调用方', () => {
    const spy = vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('denied')
    })

    expect(() => trackEvent('recharge_click', { dramaId: 9301 })).not.toThrow()
    spy.mockRestore()
  })
})