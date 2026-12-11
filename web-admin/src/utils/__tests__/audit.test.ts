import { describe, expect, it } from 'vitest'
import { actionText, detailParts, detailText, targetText } from '../audit'

describe('targetText', () => {
  it('类型和 ID 都有时拼「剧 #9301」', () => {
    expect(targetText({ targetLabel: '剧', targetType: 'drama', targetId: '9301' })).toBe('剧 #9301')
  })

  it('缺标签时退回原始类型串', () => {
    expect(targetText({ targetLabel: '', targetType: 'unknown', targetId: '1' })).toBe('unknown #1')
  })

  it('只有类型时只显示类型', () => {
    expect(targetText({ targetLabel: '分集', targetType: 'episode', targetId: '' })).toBe('分集')
  })

  it('只有 ID 时补 # 前缀', () => {
    expect(targetText({ targetLabel: '', targetType: '', targetId: '7' })).toBe('#7')
  })

  it('都没有给占位', () => {
    expect(targetText({ targetLabel: '', targetType: '', targetId: '' })).toBe('-')
  })
})

describe('actionText', () => {
  it('优先中文标签', () => {
    expect(actionText({ actionLabel: '上架剧', action: 'drama.publish' })).toBe('上架剧')
  })

  it('未知动作显示原始串', () => {
    expect(actionText({ actionLabel: '', action: 'custom.thing' })).toBe('custom.thing')
  })

  it('全空给占位', () => {
    expect(actionText({ actionLabel: '', action: '' })).toBe('-')
  })
})

describe('detailParts', () => {
  it('账号域的中文说明原样一条', () => {
    expect(detailParts({ detail: 'operator01 停用', targetType: 'admin_user' })).toEqual([
      { label: '说明', value: 'operator01 停用' },
    ])
  })

  it('剧状态 JSON 翻译成中文状态', () => {
    expect(detailParts({ detail: '{"from":2,"to":1,"episodes":4}', targetType: 'drama' })).toEqual([
      { label: '原状态', value: '下线' },
      { label: '新状态', value: '上线' },
      { label: '集数', value: '4' },
    ])
  })

  it('分集状态按分集语义翻译', () => {
    expect(detailParts({ detail: '{"from":1,"to":3}', targetType: 'episode' })).toEqual([
      { label: '原状态', value: '可播放' },
      { label: '新状态', value: '已下架' },
    ])
  })

  it('布尔值翻成是与否，null 给占位', () => {
    expect(
      detailParts({ detail: '{"free":true,"coinPrice":0,"categoryId":null}', targetType: 'episode' })
    ).toEqual([
      { label: '免费', value: '是' },
      { label: '金币价', value: '0' },
      { label: '分类', value: '-' },
    ])
  })

  it('未知字段保留原名，不吞', () => {
    expect(detailParts({ detail: '{"weirdKey":"x"}', targetType: 'drama' })).toEqual([
      { label: 'weirdKey', value: 'x' },
    ])
  })

  it('坏 JSON 退回原文', () => {
    expect(detailParts({ detail: '{"from":', targetType: 'drama' })).toEqual([
      { label: '说明', value: '{"from":' },
    ])
  })

  it('空说明返回空数组', () => {
    expect(detailParts({ detail: '   ', targetType: 'drama' })).toEqual([])
  })
})

describe('detailText', () => {
  it('JSON 拼成一句话', () => {
    expect(detailText({ detail: '{"from":2,"to":1,"episodes":4}', targetType: 'drama' })).toBe(
      '原状态：下线、新状态：上线、集数：4'
    )
  })

  it('中文说明直接返回，不加前缀', () => {
    expect(detailText({ detail: 'admin 新建，超级管理员', targetType: 'admin_user' })).toBe(
      'admin 新建，超级管理员'
    )
  })

  it('空说明给占位', () => {
    expect(detailText({ detail: '', targetType: 'drama' })).toBe('-')
  })
})