import { describe, expect, it } from 'vitest'
import { coverTone } from '../cover'

describe('coverTone', () => {
  it('同一标题每次都是同一档', () => {
    expect(coverTone('隐婚总裁请签字')).toBe(coverTone('隐婚总裁请签字'))
  })

  it('只落在 a-e 五档，空标题也不报错', () => {
    const titles = ['', '重生', '隐婚总裁请签字', 'The Last Empress', '总裁的替身新娘']
    for (const title of titles) {
      expect(['a', 'b', 'c', 'd', 'e']).toContain(coverTone(title))
    }
  })

  it('不同标题会散到不同档位', () => {
    const tones = new Set(
      ['重生', '隐婚总裁请签字', '总裁的替身新娘', '千金归来', '闪婚老公是首富'].map(coverTone),
    )
    expect(tones.size).toBeGreaterThanOrEqual(3)
  })
})