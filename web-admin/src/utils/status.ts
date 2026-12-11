const DRAMA_STATUS: Record<number, { text: string; type: 'info' | 'success' | 'danger' }> = {
  0: { text: '草稿', type: 'info' },
  1: { text: '上线', type: 'success' },
  2: { text: '下线', type: 'danger' },
}

const EPISODE_STATUS: Record<number, { text: string; type: 'info' | 'success' | 'danger' | 'warning' }> = {
  0: { text: '待转码', type: 'warning' },
  1: { text: '可播', type: 'success' },
  2: { text: '转码失败', type: 'danger' },
  3: { text: '已下架', type: 'info' },
}

const UNKNOWN = { text: '未知', type: 'info' as const }

export function dramaStatus(code: number) {
  return DRAMA_STATUS[code] ?? UNKNOWN
}

export function episodeStatus(code: number) {
  return EPISODE_STATUS[code] ?? UNKNOWN
}

export function canPublish(status: number) {
  return status === 0 || status === 2
}

export function canOffline(status: number) {
  return status === 1
}