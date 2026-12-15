/**
 * P14-02 剧集卡与三页一致性守卫
 *
 * 守的是「三页共用一套卡与头部」这件事：角标形状、热度写法、吸顶头部、
 * 横向容器渐隐、遮罩只在一处定义。具体像素不测。
 */
import { describe, expect, it } from 'vitest'

import home from './HomeView.vue?raw'
import theater from './TheaterView.vue?raw'
import ranking from './RankingView.vue?raw'
import collection from './CollectionView.vue?raw'
import rail from '../components/CollectionRail.vue?raw'
import poster from '../components/PosterCover.vue?raw'
import heatTag from '../components/HeatTag.vue?raw'
import theme from '../styles/theme.css?raw'
import app from '../App.vue?raw'

describe('剧集卡与页面头部', () => {
  it('遮罩只在 PosterCover 里定义一次', () => {
    expect(poster).toContain('class="veil"')
    expect(poster).toMatch(/\.veil\s*\{[^}]*linear-gradient/)
    expect(poster).toMatch(/\.poster\s*\{[^}]*inset 0 0 0 1px var\(--hairline\)/)
    // 页面不再各自叠一层底部渐隐
    expect(home).not.toContain('class="shade"')
  })

  it('三页角标统一为玻璃胶囊', () => {
    for (const page of [home, theater, collection]) {
      expect(page).toMatch(/\.badge\s*\{[^}]*var\(--radius-pill\)/)
      expect(page).toMatch(/\.badge\s*\{[^}]*var\(--surface-glass\)/)
    }
    // 剧场角标从右下挪到左上，和首页对齐
    expect(theater).toMatch(/\.badge\s*\{[^}]*top:\s*6px/)
    expect(theater).not.toMatch(/\.badge\s*\{[^}]*bottom:\s*6px/)
  })

  it('热度写法统一：全站只有一份 HeatTag，页面不再各画火苗', () => {
    expect(heatTag).toMatch(/\.heat\s*\{[^}]*var\(--gold\)/)
    expect(heatTag).toContain('<svg')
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
describe('P15-03 专题页沿用同一套卡', () => {
  it('角标、热度、封面都复用，不另画一套', () => {
    expect(collection).toContain('<PosterCover')
    expect(collection).toContain('<HeatTag')
    expect(collection).toMatch(/\.badge\s*\{[^}]*var\(--radius-pill\)/)
    expect(collection).toMatch(/\.badge\s*\{[^}]*var\(--surface-glass\)/)
    expect(collection).not.toContain('🔥')
  })

  it('两列网格与吸顶头部和首页一致', () => {
    expect(collection).toMatch(/\.grid\s*\{[^}]*grid-template-columns:\s*repeat\(2, 1fr\)/)
    expect(collection).toMatch(/\.top\s*\{[^}]*var\(--head-bg\)/)
    expect(collection).toMatch(/\.top\s*\{[^}]*backdrop-filter:\s*blur/)
  })

  it('下架专题走空态，不给 404 白屏', () => {
    expect(collection).toContain("'这个专题已下线'")
    expect(collection).toContain('回首页')
  })
})

describe('P15-04 首页与剧场的专题入口', () => {
  it('两页都挂了同一份入口组件，入口不会被后续重构悄悄丢掉', () => {
    expect(home).toContain('<CollectionRail />')
    expect(theater).toContain('<CollectionRail page="theater" />')
    // 首页放在题材 chips 之下、排序行之上（D-72）
    expect(home.indexOf('<CollectionRail />')).toBeGreaterThan(home.indexOf('class="cats"'))
    expect(home.indexOf('<CollectionRail />')).toBeLessThan(home.indexOf('class="sorts"'))
  })

  it('入口卡带沿用两端渐隐，卡片高度压在 96px 不抢首屏', () => {
    expect(rail).toMatch(/mask-image:\s*var\(--edge-fade\)/)
    expect(rail).toMatch(/-webkit-mask-image:\s*var\(--edge-fade\)/)
    expect(rail).toMatch(/\.ccard\s*\{[^}]*height:\s*96px/)
    expect(rail).toMatch(/\.ccard\s*\{[^}]*flex:\s*0 0 200px/)
  })

  it('卡片上不重复「专题」二字，小标题说明一次就够', () => {
    expect(rail).toContain('class="band-title"')
    expect(rail).not.toContain('专题·')
    expect(rail).not.toMatch(/class="name">专题/)
  })
})

describe('P17-01 剧场稀疏组与统一错误态', () => {
  it('一组只有一两部时铺满一行，多剧的组仍按 108 横滑', () => {
    expect(theater).toMatch(/:class="\{ sparse: s\.dramas\.length <= 2 \}"/)
    expect(theater).toMatch(/\.rail\.sparse \.card\s*\{[^}]*flex:\s*1 1 0/)
    expect(theater).toMatch(/\.card\s*\{[^}]*flex:\s*0 0 108px/)
  })

  it('错误态只定义一次，页面不再各写一份 .state / .retry', () => {
    expect(theme).toMatch(/\.state\s*\{[^}]*flex-direction:\s*column/)
    expect(theme).toMatch(/\.state::before/)
    expect(theme).toMatch(/\.retry\s*\{[^}]*var\(--radius-pill\)/)
    for (const page of [home, theater, ranking, collection]) {
      expect(page).not.toMatch(/^\.state\s*\{/m)
      expect(page).not.toMatch(/^\.retry\s*\{/m)
    }
  })
})
