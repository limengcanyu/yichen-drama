/**
 * 复制文本。CLIPBOARD API 在 iframe、无用户激活或权限被拒时可能既不 resolve 也不 reject，
 * 直接 await 会让按钮永远没反馈；所以加超时竞速，失败再走 textarea 兜底。
 */

const TIMEOUT_MS = 1200

export async function copyText(text: string): Promise<boolean> {
  const clipboard = typeof navigator !== 'undefined' ? navigator.clipboard : undefined
  if (clipboard?.writeText) {
    try {
      const ok = await Promise.race([
        clipboard.writeText(text).then(() => true),
        new Promise<boolean>((resolve) => setTimeout(() => resolve(false), TIMEOUT_MS))
      ])
      if (ok) return true
    } catch {
      // 走到兜底
    }
  }
  return legacyCopy(text)
}

function legacyCopy(text: string): boolean {
  if (typeof document === 'undefined') return false
  const area = document.createElement('textarea')
  area.value = text
  area.setAttribute('readonly', '')
  area.style.position = 'fixed'
  area.style.top = '-1000px'
  document.body.appendChild(area)
  area.select()
  let ok = false
  try {
    ok = document.execCommand('copy')
  } catch {
    ok = false
  }
  area.remove()
  return ok
}