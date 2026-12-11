import { describe, expect, it } from 'vitest'
import { canOffline, canPublish, dramaStatus, episodeStatus } from '../status'

describe('status', () => {
  it('剧状态文案', () => {
    expect(dramaStatus(0)).toEqual({ text: '草稿', type: 'info' })
    expect(dramaStatus(1).text).toBe('上线')
    expect(dramaStatus(2).text).toBe('下线')
  })

  it('未知剧状态兜底', () => {
    expect(dramaStatus(9).text).toBe('未知')
  })

  it('集状态文案', () => {
    expect(episodeStatus(0).text).toBe('待转码')
    expect(episodeStatus(1).text).toBe('可播')
    expect(episodeStatus(2).type).toBe('danger')
    expect(episodeStatus(3).text).toBe('已下架')
  })

  it('上架只有草稿和下线可点', () => {
    expect(canPublish(0)).toBe(true)
    expect(canPublish(2)).toBe(true)
    expect(canPublish(1)).toBe(false)
  })

  it('下架只有上线可点', () => {
    expect(canOffline(1)).toBe(true)
    expect(canOffline(0)).toBe(false)
  })
})
