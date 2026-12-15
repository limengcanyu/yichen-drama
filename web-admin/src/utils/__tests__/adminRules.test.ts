import { describe, expect, it } from 'vitest'
import {
  can,
  canDisable,
  checkPassword,
  checkUsername,
  disableHint,
  isSelf,
  roleLabel,
  roles,
} from '../adminRules'

const SUPER_CAPS = ['CONTENT_WRITE', 'CONTENT_DELETE', 'COLLECTION_WRITE', 'COLLECTION_DELETE',
  'ACCOUNT_MANAGE', 'AUDIT_VIEW', 'PARTITION_MAINTAIN']
const OPERATOR_CAPS = ['CONTENT_WRITE', 'COLLECTION_WRITE']

describe('能力位判定', () => {
  it('清单里有这一位才算有权限', () => {
    expect(can(SUPER_CAPS, 'ACCOUNT_MANAGE')).toBe(true)
    expect(can(OPERATOR_CAPS, 'ACCOUNT_MANAGE')).toBe(false)
    expect(can(OPERATOR_CAPS, 'CONTENT_WRITE')).toBe(true)
    expect(can(OPERATOR_CAPS, 'CONTENT_DELETE')).toBe(false)
    expect(can(OPERATOR_CAPS, 'PARTITION_MAINTAIN')).toBe(false)
  })

  it('没有清单一律 false，不回退到角色', () => {
    expect(can(undefined, 'CONTENT_WRITE')).toBe(false)
    expect(can(null, 'CONTENT_WRITE')).toBe(false)
    expect(can([], 'CONTENT_WRITE')).toBe(false)
  })

  it('角色文案与下拉项', () => {
    expect(roleLabel('SUPER_ADMIN')).toBe('超管')
    expect(roleLabel('OPERATOR')).toBe('运营')
    expect(roles().map((r) => r.value)).toEqual(['OPERATOR', 'SUPER_ADMIN'])
  })
})

describe('自我与停用判定', () => {
  const me = { id: 1, status: 1 }
  const other = { id: 2, status: 1 }
  const disabled = { id: 3, status: 2 }

  it('认出自己', () => {
    expect(isSelf(me, 1)).toBe(true)
    expect(isSelf(other, 1)).toBe(false)
    expect(isSelf(me, undefined)).toBe(false)
  })

  it('自己的账号不能停用', () => {
    expect(canDisable(me, 1)).toBe(false)
    expect(disableHint(me, 1)).toBe('不能停用自己')
    expect(canDisable(other, 1)).toBe(true)
    expect(disableHint(other, 1)).toBe('')
  })

  it('已停用的账号不再给停用', () => {
    expect(canDisable(disabled, 1)).toBe(false)
    expect(disableHint(disabled, 1)).toBe('该账号已停用')
  })
})

describe('前端预校验与服务端同规则', () => {
  it('用户名 4–32 位字母数字下划线', () => {
    expect(checkUsername('operator01')).toBe('')
    expect(checkUsername('Ops_2026')).toBe('')
    expect(checkUsername('abc')).toContain('4–32')
    expect(checkUsername('op erator')).toContain('4–32')
    expect(checkUsername('张三abcd')).toContain('4–32')
    expect(checkUsername('a'.repeat(33))).toContain('4–32')
  })

  it('密码 8–64 位且含字母数字', () => {
    expect(checkPassword('yc-admin-2026')).toBe('')
    expect(checkPassword('a1234567')).toBe('')
    expect(checkPassword('short1')).toContain('8–64')
    expect(checkPassword('abcdefgh')).toContain('字母和数字')
    expect(checkPassword('12345678')).toContain('字母和数字')
    expect(checkPassword('a1'.repeat(40))).toContain('8–64')
  })
})
