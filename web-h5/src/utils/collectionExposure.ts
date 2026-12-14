/**
 * 专题带曝光（P16-04，D-85 / D-103～D-105）。
 *
 * 卡片 50% 可见并停留 1 秒才算一次曝光；同会话同一专题只报一次。
 * 没有 IntersectionObserver 的环境（老 WebView、单测）整块不报，
 * 不做 scroll + getBoundingClientRect 的兜底——那会造出第二套口径。
 */
import { trackEvent } from '../api/events'

const RATIO = 0.5
const STAY_MS = 1000
const SEEN_KEY = 'yc.track.collection.shown'

export interface ShowWatcher {
  observe(el: Element, id: number): void
  disconnect(): void
}

function readSeen(): number[] {
  try {
    const raw = sessionStorage.getItem(SEEN_KEY)
    const list = raw ? JSON.parse(raw) : []
    return Array.isArray(list) ? list.filter((v) => typeof v === 'number') : []
  } catch {
    // 隐私模式或存储被禁：当成没报过，多报总比不报好定位
    return []
  }
}

function markSeen(id: number): void {
  try {
    const list = readSeen()
    if (!list.includes(id)) sessionStorage.setItem(SEEN_KEY, JSON.stringify([...list, id]))
  } catch {
    // 同上，存储不可用不影响上报
  }
}

export function createCollectionShowWatcher(page: string): ShowWatcher {
  const noop: ShowWatcher = { observe: () => undefined, disconnect: () => undefined }
  if (typeof IntersectionObserver === 'undefined') return noop

  const ids = new WeakMap<Element, number>()
  const timers = new Map<Element, number>()

  const io = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        const el = entry.target
        const id = ids.get(el)
        if (id === undefined) continue

        if (entry.isIntersecting && entry.intersectionRatio >= RATIO) {
          if (timers.has(el) || readSeen().includes(id)) continue
          const timer = window.setTimeout(() => {
            timers.delete(el)
            if (readSeen().includes(id)) return
            markSeen(id)
            trackEvent('collection_show', { collectionId: id, page })
            io.unobserve(el)
          }, STAY_MS)
          timers.set(el, timer)
        } else {
          const timer = timers.get(el)
          if (timer !== undefined) {
            clearTimeout(timer)
            timers.delete(el)
          }
        }
      }
    },
    { threshold: [RATIO] }
  )

  return {
    observe(el, id) {
      ids.set(el, id)
      io.observe(el)
    },
    disconnect() {
      for (const timer of timers.values()) clearTimeout(timer)
      timers.clear()
      io.disconnect()
    }
  }
}