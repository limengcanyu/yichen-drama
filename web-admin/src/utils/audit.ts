import type { AdminAuditLog } from '../api/types'

/** 已知动作，用于筛选下拉。未知动作仍会出现在列表里，只是不在下拉选项中。 */
export const ACTIONS: Array<{ value: string; label: string }> = [
  { value: 'drama.create', label: '新建剧' },
  { value: 'drama.update', label: '编辑剧' },
  { value: 'drama.publish', label: '上架剧' },
  { value: 'drama.offline', label: '下架剧' },
  { value: 'drama.cover', label: '更换封面' },
  { value: 'episode.create', label: '新建分集' },
  { value: 'episode.update', label: '编辑分集' },
  { value: 'episode.upload', label: '上传源片' },
  { value: 'episode.online', label: '恢复分集' },
  { value: 'episode.offline', label: '下架分集' },
  { value: 'ADMIN_CREATE', label: '新建账号' },
  { value: 'ADMIN_STATUS', label: '启用/停用账号' },
  { value: 'ADMIN_ROLE', label: '修改角色' },
  { value: 'ADMIN_RESET_PASSWORD', label: '重置密码' },
  { value: 'USER_PHONE_VIEW', label: '查看用户手机号' },
]

export const TARGET_TYPES: Array<{ value: string; label: string }> = [
  { value: 'drama', label: '剧' },
  { value: 'episode', label: '分集' },
  { value: 'admin_user', label: '后台账号' },
  { value: 'APP_USER', label: '观众用户' },
]

/** 对象展示：有类型和 id 时拼「剧 #9301」，缺哪个就少哪个，不显示「#」孤零零 */
export function targetText(row: Pick<AdminAuditLog, 'targetLabel' | 'targetType' | 'targetId'>): string {
  const type = row.targetLabel || row.targetType
  const id = row.targetId?.trim()
  if (type && id) return `${type} #${id}`
  if (type) return type
  if (id) return `#${id}`
  return '-'
}

/** 动作标签兜底：后端已给中文，缺失时回原始串 */
export function actionText(row: Pick<AdminAuditLog, 'actionLabel' | 'action'>): string {
  return row.actionLabel || row.action || '-'
}

/**
 * detail 有两种历史形态：内容域写的是 JSON（{"from":2,"to":1}），账号域写的是中文串。
 * 这里把 JSON 翻译成「字段：值」，让运营看得懂，也不改库里的历史数据。
 */
const KEY_LABELS: Record<string, string> = {
  title: '剧名',
  titleBefore: '原剧名',
  titleAfter: '新剧名',
  subtitle: '副标题',
  slug: '短标识',
  categoryId: '分类',
  from: '原状态',
  to: '新状态',
  episodes: '集数',
  totalEpisodes: '总集数',
  dramaId: '剧 ID',
  no: '集号',
  free: '免费',
  coinPrice: '金币价',
  key: '对象路径',
  taskId: '转码任务',
  sort: '排序',
  status: '状态',
}

const DRAMA_STATUS: Record<number, string> = { 0: '草稿', 1: '上线', 2: '下线' }
const EPISODE_STATUS: Record<number, string> = { 0: '待转码', 1: '可播放', 2: '转码失败', 3: '已下架' }

export interface DetailPart {
  label: string
  value: string
}

function displayValue(targetType: string, key: string, value: unknown): string {
  if (value === null || value === undefined || value === '') return '-'
  if (typeof value === 'boolean') return value ? '是' : '否'
  if ((key === 'from' || key === 'to') && typeof value === 'number') {
    const table = targetType === 'episode' ? EPISODE_STATUS : DRAMA_STATUS
    return table[value] ?? String(value)
  }
  return String(value)
}

/** 拆成键值对，供抽屉逐行展示；非 JSON 的中文说明原样一条 */
export function detailParts(
  row: Pick<AdminAuditLog, 'detail' | 'targetType'>
): DetailPart[] {
  const raw = row.detail?.trim() ?? ''
  if (!raw) return []
  if (!raw.startsWith('{')) return [{ label: '说明', value: raw }]

  let parsed: unknown
  try {
    parsed = JSON.parse(raw)
  } catch {
    return [{ label: '说明', value: raw }]
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    return [{ label: '说明', value: raw }]
  }
  return Object.entries(parsed as Record<string, unknown>).map(([key, value]) => ({
    label: KEY_LABELS[key] ?? key,
    value: displayValue(row.targetType, key, value),
  }))
}

/** 表格单行展示：一句话读完，长内容交给 tooltip 与抽屉 */
export function detailText(row: Pick<AdminAuditLog, 'detail' | 'targetType'>): string {
  const parts = detailParts(row)
  if (!parts.length) return '-'
  return parts.map((p) => (p.label === '说明' ? p.value : `${p.label}：${p.value}`)).join('、')
}