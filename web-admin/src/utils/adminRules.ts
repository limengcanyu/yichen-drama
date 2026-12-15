import type { AdminAccount } from '../api/types'

/** 能力位名字与后端 `AdminCapability` 枚举一一对应。 */
export type Capability =
  | 'CONTENT_WRITE'
  | 'CONTENT_DELETE'
  | 'COLLECTION_WRITE'
  | 'COLLECTION_DELETE'
  | 'ACCOUNT_MANAGE'
  | 'AUDIT_VIEW'
  | 'PARTITION_MAINTAIN'

/** 清单由服务端下发；没有清单就一律不算有权限，不拿角色兜底。 */
export function can(capabilities: string[] | undefined | null, capability: Capability): boolean {
  return Array.isArray(capabilities) && capabilities.includes(capability)
}

export function roleLabel(role: string): string {
  return role === 'SUPER_ADMIN' ? '超管' : '运营'
}

export function roles(): { label: string; value: string }[] {
  return [
    { label: '运营', value: 'OPERATOR' },
    { label: '超管', value: 'SUPER_ADMIN' },
  ]
}

export function isSelf(row: Pick<AdminAccount, 'id'>, actorId?: number): boolean {
  return actorId !== undefined && row.id === actorId
}

/** 停用按钮：只有启用中的非自己账号可点，自己的按钮置灰并说明原因。 */
export function canDisable(row: Pick<AdminAccount, 'id' | 'status'>, actorId?: number): boolean {
  return row.status === 1 && !isSelf(row, actorId)
}

/** 只在目标行给提示，不在全局提示，避免误解。 */
export function disableHint(row: Pick<AdminAccount, 'id' | 'status'>, actorId?: number): string {
  if (isSelf(row, actorId)) return '不能停用自己'
  if (row.status !== 1) return '该账号已停用'
  return ''
}

/** 用户名规则与服务端一致：4–32 位字母、数字、下划线。 */
export function checkUsername(username: string): string {
  if (!/^[A-Za-z0-9_]{4,32}$/.test(username)) {
    return '4–32 位字母、数字或下划线'
  }
  return ''
}

/** 密码规则与服务端一致：8–64 位，字母与数字都要有。 */
export function checkPassword(password: string): string {
  if (password.length < 8 || password.length > 64) return '密码需 8–64 位'
  if (!/[A-Za-z]/.test(password) || !/\d/.test(password)) return '密码需同时包含字母和数字'
  return ''
}