/**
 * P14-02 剧集卡与三页一致性守卫
 *
 * 守的是「三页共用一套卡与头部」这件事：角标形状、热度写法、吸顶头部、
 * 横向容器渐隐、遮罩只在一处定义。具体像素不测。
 */
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const here = dirname(fileURLToPath(import.meta.url))
const read = (p: string) => readFileSync(resolve(here, p), 'utf8')

const home = read('./HomeView.vue')
const theater = read('./TheaterView.vue')
const ranking = read('./RankingView.vue')
const poster = read('../components/PosterCover.vue')
const theme = read('../styles/theme.css')

describe('剧集卡与页面头部', () => {
  it('遮罩只在 PosterCover 里定义一次', () => {
    expect(poster).toContain('class="veil"')
    expect(poster).toMatch(/\.veil\s*\{[^}]*linear-gradient/)
    expect(poster).toMatch(/\.poster\s*\{[^}]*inset 0 0 0 1px var\(--hairline\)/)
    // 页面不再各自叠一层底部渐隐
    expect(home).not.toContain('class="shade"')
  })

  it('三页角标统一为玻璃胶囊', () => {
    for (const page of [home, theater]) {
      expect(page).toMatch(/\.badge\s*\{[^}]*var\(--radius-pill\)/)
      expect(page).toMatch(/\.badge\s*\{[^}]*var\(--surface-glass\)/)
    }
    // 剧场角标从右下挪到左上，和首页对齐
    expect(theater).toMatch(/\.badge\s*\{[^}]*top:\s*6px/)
    expect(theater).not.toMatch(/\.badge\s*\{[^}]*bottom:\s*6px/)
  })

  it('热度写法统一：全站只有一份 HeatTag，页面不再各画火苗', () => {
    const tag = read('../components/HeatTag.vue')
    expect(tag).toMatch(/\.heat\s*\{[^}]*var\(--gold\)/)
    expect(tag).toContain('<svg')
    for (const page of [home, ranking]) {
      expect(page).toContain('<HeatTag')
      expect(page).not.toContain('🔥')
      // 页面只留定位，不再自己写颜色和火苗
      expect(page).not.toMatch(/\.heat\s*\{[^}]*--gold/)
    }
  })

  it('三页吸顶头部都透出底色并模糊，不再写死 --bg', () => {
    for (const page of [home, theater, ranking]) {
      expect(page).toMatch(/\.top\s*\{[^}]*var\(--head-bg\)/)
      expect(page).toMatch(/\.top\s*\{[^}]*backdrop-filter:\s*blur/)
      expect(page).not.toMatch(/\.top\s*\{[^}]*linear-gradient\(180deg, var\(--bg\) 72%/)
    }
    expect(theme).toMatch(/--head-bg:\s*linear-gradient/)
  })

  it('横向容器两端渐隐，Safari 前缀一起写', () => {
    for (const page of [home, theater]) {
      expect(page).toMatch(/mask-image:\s*var\(--edge-fade\)/)
      expect(page).toMatch(/-webkit-mask-image:\s*var\(--edge-fade\)/)
      // 渐隐要有留白承接，否则首尾卡片的字会被吃掉
      expect(page).toMatch(/\.(cats|rail)\s*\{[^}]*padding-left:\s*1[24]px/)
    }
    expect(theme).toContain('--edge-fade:')
  })

  it('.screen 不用 overflow-x: hidden，否则吸顶头部失效', () => {
    const app = read('../App.vue')
    expect(app).toMatch(/\.screen\s*\{[^}]*overflow-x:\s*clip/)
    expect(app).not.toMatch(/\.screen\s*\{[^}]*overflow-x:\s*hidden/)
  })

  it('卡片按压统一走 .tap，主色 chip 用渐变', () => {
    expect(home).toContain('class="card tap"')
    expect(home).not.toContain('.card:active .cover')
    expect(home).toMatch(/\.chip\.on\s*\{[^}]*var\(--accent-grad\)/)
    expect(ranking).toMatch(/\.row:active\s*\{[^}]*var\(--surface-2\)/)
  })
})