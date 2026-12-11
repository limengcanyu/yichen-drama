const PAD = (n: number) => String(n).padStart(2, '0')

/** 后端时间统一毫秒时间戳，空值显示 -。 */
export function formatTime(ms?: number | null): string {
  if (!ms) return '-'
  const d = new Date(ms)
  if (Number.isNaN(d.getTime())) return '-'
  return `${d.getFullYear()}-${PAD(d.getMonth() + 1)}-${PAD(d.getDate())} ${PAD(d.getHours())}:${PAD(d.getMinutes())}`
}

export const MAX_UPLOAD_BYTES = 500 * 1024 * 1024

export interface FileCheck {
  ok: boolean
  message?: string
  ext?: string
}

/** 只收 mp4；大小上限 500MB。后端预签名不拦大小，这里先挡。 */
export function checkVideoFile(file: File): FileCheck {
  const ext = file.name.split('.').pop()?.toLowerCase() ?? ''
  if (ext !== 'mp4' || (file.type && file.type !== 'video/mp4')) {
    return { ok: false, message: '只支持 mp4 文件' }
  }
  if (file.size > MAX_UPLOAD_BYTES) {
    return { ok: false, message: '文件超过 500MB，请先压缩' }
  }
  return { ok: true, ext }
}

export function extOf(name: string): string {
  return name.split('.').pop()?.toLowerCase() ?? ''
}

export function formatDuration(sec: number): string {
  if (!sec) return '-'
  return `${Math.floor(sec / 60)}:${PAD(sec % 60)}`
}