import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import DramaView from './DramaView.vue'
import type { DramaDetail } from '../api/types'

vi.mock('../api/content', () => ({
  getDrama: vi.fn()
}))

vi.mock('../api/favorite', () => ({
  toggleFavorite: vi.fn()
}))

const contentApi = await import('../api/content')
const { useAuthStore } = await import('../stores/auth')

const Blank = { template: '<div />' }

const detail: DramaDetail = {
  id: 9301,
  title: '隐婚三年',
  slug: 'demo-9301',
  totalEpisodes: 2,
  heat: 1200,
  episodes: [
    { id: 1, no: 1, title: '契约', durationSec: 120, free: true, coinPrice: 0, locked: false },
    { id: 2, no: 2, title: '反转', durationSec: 120, free: false, coinPrice: 30, locked: true }
  ]
}

async function mountDetail(loggedIn: boolean) {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.accessToken = loggedIn ? 'token' : ''
  auth.user = loggedIn ? { id: 1, nickname: '观众', phone: '13900001111' } : null

  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/drama/:dramaId', component: DramaView },
      { path: '/play/:dramaId/:no', component: Blank },
      { path: '/login', component: Blank }
    ]
  })
  await router.push('/drama/9301')
  await router.isReady()

  const wrapper = mount(DramaView, {
    props: { dramaId: '9301' },
    global: { plugins: [router, pinia], stubs: { RouterLink: { template: '<a><slot /></a>' } } }
  })
  await flush()
  return { wrapper, router }
}

function flush() {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

describe('DramaView 选集跳转', () => {
  beforeEach(() => {
    vi.mocked(contentApi.getDrama).mockResolvedValue(detail)
  })

  it('已登录点付费集，直接进播放页（解锁在播放页里做）', async () => {
    const { wrapper, router } = await mountDetail(true)
    const eps = wrapper.findAll('.ep')
    expect(eps).toHaveLength(2)

    await eps[1]!.trigger('click')
    await flush()

    expect(router.currentRoute.value.fullPath).toBe('/play/9301/2')
  })

  it('未登录点付费集，先去登录并带上回跳地址', async () => {
    const { wrapper, router } = await mountDetail(false)
    await wrapper.findAll('.ep')[1]!.trigger('click')
    await flush()

    expect(router.currentRoute.value.path).toBe('/login')
    expect(router.currentRoute.value.query.redirect).toBe('/drama/9301')
  })

  it('点免费集直接进播放页', async () => {
    const { wrapper, router } = await mountDetail(false)
    await wrapper.findAll('.ep')[0]!.trigger('click')
    await flush()

    expect(router.currentRoute.value.fullPath).toBe('/play/9301/1')
  })
})