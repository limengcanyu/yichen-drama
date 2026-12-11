import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import LoginView from './LoginView.vue'

vi.mock('../api/auth', () => ({
  sendSmsCode: vi.fn(),
  login: vi.fn(),
  refreshToken: vi.fn(),
  logout: vi.fn()
}))

const authApi = await import('../api/auth')

const Blank = { template: '<div />' }

async function mountLogin() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', component: LoginView },
      { path: '/', component: Blank },
      { path: '/policy/terms', component: Blank },
      { path: '/policy/privacy', component: Blank }
    ]
  })
  await router.push('/login')
  await router.isReady()

  const wrapper = mount(LoginView, {
    global: {
      plugins: [router],
      stubs: { RouterLink: { template: '<a><slot /></a>' } }
    }
  })
  return wrapper
}

async function fillForm(wrapper: Awaited<ReturnType<typeof mountLogin>>) {
  const inputs = wrapper.findAll('input')
  await inputs[0]!.setValue('13900001111')
  await inputs[1]!.setValue('123456')
}

describe('LoginView 协议勾选', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    vi.mocked(authApi.login).mockReset()
    vi.mocked(authApi.login).mockResolvedValue({
      accessToken: 'a',
      refreshToken: 'r',
      user: { id: 1, phone: '139****1111', nickname: '测试' }
    } as never)
  })

  it('loginRequiresAgreement：未勾选点登录不发请求并提示', async () => {
    const wrapper = await mountLogin()
    await fillForm(wrapper)

    await wrapper.find('button.submit').trigger('click')

    expect(authApi.login).not.toHaveBeenCalled()
    expect(wrapper.text()).toContain('请先勾选')
    expect(wrapper.find('.agree.warn').exists()).toBe(true)
  })

  it('loginAfterAgree：勾选后正常提交', async () => {
    const wrapper = await mountLogin()
    await fillForm(wrapper)

    await wrapper.find('.check').trigger('click')
    expect(wrapper.find('.check.on').exists()).toBe(true)

    await wrapper.find('button.submit').trigger('click')

    expect(authApi.login).toHaveBeenCalledWith('13900001111', '123456')
    expect(wrapper.find('.agree.warn').exists()).toBe(false)
  })

  it('agreementIsNotPreselected：勾选框默认不选中', async () => {
    const wrapper = await mountLogin()
    expect(wrapper.find('.check.on').exists()).toBe(false)
    expect(wrapper.text()).toContain('我已阅读并同意')
  })
})