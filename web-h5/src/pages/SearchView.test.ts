import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import SearchView from './SearchView.vue'
import { SEARCH_HISTORY_KEY } from '../utils/searchHistory'
import type { DramaBrief, PageResult } from '../api/types'

vi.mock('../api/content', () => ({
  listDramas: vi.fn(),
  searchDramas: vi.fn()
}))

const contentApi = await import('../api/content')

const Blank = { template: '<div />' }

const sample: DramaBrief = {
  id: 9302,
  title: '重生之我在都市当大佬',
  slug: 'demo-9302',
  subtitle: '一夜暴富的代价',
  totalEpisodes: 2,
  heat: 800
}

function page(list: DramaBrief[] = []): PageResult<DramaBrief> {
  return { list, total: list.length, page: 1, size: 12 }
}

function flush() {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

async function mountSearch(path = '/search') {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/search', component: SearchView },
      { path: '/drama/:dramaId', component: Blank },
      { path: '/', component: Blank }
    ]
  })
  await router.push(path)
  await router.isReady()

  const wrapper = mount(SearchView, { global: { plugins: [router] } })
  await flush()
  return { wrapper, router }
}

function seedHistory(list: string[]) {
  localStorage.setItem(SEARCH_HISTORY_KEY, JSON.stringify(list))
}

describe('SearchView 最近搜索', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.mocked(contentApi.listDramas).mockResolvedValue(page([sample]))
    vi.mocked(contentApi.searchDramas).mockResolvedValue(page([sample]))
  })

  it('没有历史时整块不出现', async () => {
    const { wrapper } = await mountSearch()
    expect(wrapper.find('.recent').exists()).toBe(false)
    expect(wrapper.text()).not.toContain('最近搜索')
  })

  it('有历史时渲染 chips，最近的排在最前', async () => {
    seedHistory(['重生', '闪婚'])
    const { wrapper } = await mountSearch()

    const chips = wrapper.findAll('.recent-chip')
    expect(chips.map((c) => c.text())).toEqual(['重生', '闪婚'])
  })

  it('点历史词回填输入框并立即搜', async () => {
    seedHistory(['闪婚'])
    const { wrapper } = await mountSearch()

    await wrapper.find('.recent-chip').trigger('click')
    await flush()

    const input = wrapper.find('input').element as HTMLInputElement
    expect(input.value).toBe('闪婚')
    expect(contentApi.searchDramas).toHaveBeenCalledWith({ keyword: '闪婚', page: 1, size: 12 })
  })

  it('点清空后区块消失，localStorage 也清掉', async () => {
    seedHistory(['重生'])
    const { wrapper } = await mountSearch()

    await wrapper.find('.clear-recent').trigger('click')
    await flush()

    expect(wrapper.find('.recent').exists()).toBe(false)
    expect(localStorage.getItem(SEARCH_HISTORY_KEY)).toBeNull()
  })

  it('回车提交后把关键词记进历史', async () => {
    const { wrapper } = await mountSearch()
    await wrapper.find('input').setValue('重生')
    await wrapper.find('input').trigger('keyup.enter')
    await flush()

    expect(JSON.parse(localStorage.getItem(SEARCH_HISTORY_KEY) || '[]')).toEqual(['重生'])
  })

  it('点搜索结果也会记一次（说明这次搜索有用）', async () => {
    vi.mocked(contentApi.searchDramas).mockResolvedValue(page([sample]))
    const { wrapper, router } = await mountSearch('/search?keyword=重生')
    await flush()

    const card = wrapper.findAll('.card')[0]
    expect(card).toBeTruthy()
    await card!.trigger('click')
    await flush()

    expect(router.currentRoute.value.path).toBe('/drama/9302')
    expect(JSON.parse(localStorage.getItem(SEARCH_HISTORY_KEY) || '[]')).toEqual(['重生'])
  })
})