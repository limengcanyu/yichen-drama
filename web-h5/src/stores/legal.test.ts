import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { LEGAL_VERSION } from '../content/legal'

const { useLegalStore } = await import('./legal')

describe('legal store', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
  })

  it('defaultNotAccepted：没有本地记录时视为未同意', () => {
    const legal = useLegalStore()
    expect(legal.accepted).toBe(false)
    expect(legal.acceptedVersion).toBe('')
  })

  it('acceptPersists：同意后写入当前版本号，重建 store 仍为已同意', () => {
    const legal = useLegalStore()
    legal.accept()

    expect(legal.accepted).toBe(true)
    expect(localStorage.getItem('yc.legal.accepted')).toBe(LEGAL_VERSION)

    setActivePinia(createPinia())
    expect(useLegalStore().accepted).toBe(true)
  })

  it('versionBumpRequiresAgain：同意过旧版本，升级后要重新同意', () => {
    localStorage.setItem('yc.legal.accepted', '2020-01-01')
    const legal = useLegalStore()

    expect(legal.accepted).toBe(false)
    expect(legal.acceptedVersion).toBe('2020-01-01')

    legal.accept()
    expect(legal.accepted).toBe(true)
  })

  it('resetClears：撤回同意后清空本地记录', () => {
    const legal = useLegalStore()
    legal.accept()
    legal.reset()

    expect(legal.accepted).toBe(false)
    expect(localStorage.getItem('yc.legal.accepted')).toBeNull()
  })

  it('storageFailureFallsBack：存储不可用时按未同意处理，同意不抛错', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked')
    })
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('blocked')
    })

    setActivePinia(createPinia())
    const legal = useLegalStore()
    expect(legal.accepted).toBe(false)

    expect(() => legal.accept()).not.toThrow()
    // 写不进去就只在内存生效：本次能用，下次打开还会问
    expect(legal.accepted).toBe(true)
  })
})