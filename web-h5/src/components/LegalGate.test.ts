import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import LegalGate from './LegalGate.vue'

const routeState = vi.hoisted(() => ({ path: '/' }))

vi.mock('vue-router', async () => {
  const actual = await vi.importActual<typeof import('vue-router')>('vue-router')
  return { ...actual, useRoute: () => ({ path: routeState.path }) }
})

function mountGate() {
  return mount(LegalGate, {
    global: { stubs: { RouterLink: { template: '<a><slot /></a>' } } }
  })
}

describe('LegalGate', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    routeState.path = '/'
  })

  it('gateBlocksUntilAccepted：未同意时显示遮罩、收集项与两个协议入口', () => {
    const wrapper = mountGate()

    expect(wrapper.find('[role="dialog"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('欢迎使用易宸短剧')
    expect(wrapper.text()).toContain('手机号')
    expect(wrapper.text()).toContain('《用户协议》')
    expect(wrapper.text()).toContain('《隐私政策》')
  })

  it('gateAcceptsAndHides：点「同意并继续」后遮罩消失并落本地', async () => {
    const wrapper = mountGate()

    await wrapper.findAll('button').find((b) => b.text().includes('同意并继续'))!.trigger('click')

    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)
    expect(localStorage.getItem('yc.legal.accepted')).toBeTruthy()
  })

  it('gateRejectsStaysOpen：点「不同意」不关闭，切到说明态', async () => {
    const wrapper = mountGate()

    await wrapper.findAll('button').find((b) => b.text() === '不同意')!.trigger('click')

    expect(wrapper.find('[role="dialog"]').exists()).toBe(true)
    expect(wrapper.text()).toContain('不同意将无法使用')
    expect(localStorage.getItem('yc.legal.accepted')).toBeNull()
  })

  it('gateHidesOnPolicyPage：看协议正文时收起弹窗，回首页再盖上', async () => {
    routeState.path = '/policy/privacy'
    const wrapper = mountGate()
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false)

    routeState.path = '/'
    const back = mountGate()
    expect(back.find('[role="dialog"]').exists()).toBe(true)
  })
})