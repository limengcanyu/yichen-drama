/**
 * P14-04 播放页与选集抽屉守卫
 *
 * 播放页的控件压在视频上，这一轮守的是「别再拿字符当图标」和「交互要过渡」。
 */
import { describe, expect, it } from 'vitest'

import play from './PlayView.vue?raw'
import sheet from '../components/EpisodeSheet.vue?raw'

describe('播放页控件', () => {
  it('不再用字符或 emoji 当图标', () => {
    for (const ch of ['🔇', '🔊', '☰', '▶', '☆', '★', '↗', '🔒']) {
      expect(play).not.toContain(ch)
      expect(sheet).not.toContain(ch)
    }
  })

  it('顶部静音、右侧四钮都是 SVG', () => {
    // 静音按钮里是喇叭 path，不是文字
    expect(play).toMatch(/aria-label="muted \? '取消静音'/)
    expect(play).toContain('M4 9.6h3.1L11.8 5.7v12.6L7.1 14.4H4z')
    expect(play).toContain('class="rail-main"')
    // 四个 rail 按钮都挂了按压基元
    expect((play.match(/rail-btn tap/g) || []).length).toBe(4)
  })

  it('进度条有 thumb，已播段用主色渐变', () => {
    expect(play).toMatch(/\.progress span\s*\{[^}]*var\(--accent-grad\)/)
    expect(play).toMatch(/\.progress span::after\s*\{[^}]*border-radius:\s*50%/)
    expect(play).toMatch(/\.progress\.dragging span::after\s*\{[^}]*scale\(1\.4\)/)
  })

  it('玻璃底与圆角走 token，不写死 22px / 20px', () => {
    expect(play).toMatch(/\.rail-main\s*\{[^}]*var\(--surface-glass\)/)
    expect(play).toMatch(/\.rail-main\s*\{[^}]*var\(--radius-m\)/)
    expect(play).not.toContain('border-radius: 22px')
    expect(play).not.toContain('border-radius: 20px')
  })

  it('播完面板的推荐位与详情页同源', () => {
    expect(play).toContain('class="fin-card tap"')
    expect(play).not.toContain('.fin-card:active')
    expect(play).toMatch(/\.fin-badge\s*\{[^}]*var\(--radius-pill\)/)
    expect(play).toMatch(/\.fin-row\s*\{[^}]*mask-image:\s*var\(--edge-fade\)/)
  })

  it('推荐位四卡等高：卡宽 104、剧名预留两行', () => {
    // 4×104 + 3×10 = 446 ≤ 448 可用宽，四张正好铺满不留白
    expect(play).toMatch(/\.fin-row\s*\{[^}]*grid-auto-columns:\s*104px/)
    expect(play).toMatch(/\.fin-card h3\s*\{[^}]*min-height:\s*2\.7em/)
  })

  it('出错时标题说人话，技术原因降级成小字', () => {
    expect(play).toContain('这一集暂时播不了')
    expect(play).toContain('class="glass-detail"')
    expect(play).toMatch(/errorDetail = computed\(\(\) => message\.value\.replace/)
  })
})

describe('选集抽屉', () => {
  it('锁定集用 SVG 锁 + 金币，选中集用主色渐变', () => {
    expect(sheet).toMatch(/\.cell\.on\s*\{[^}]*var\(--accent-grad\)/)
    expect(sheet).toContain('class="lock"')
    expect(sheet).toMatch(/\.cell\.locked \.lock svg\s*\{[^}]*width:\s*9px/)
  })

  it('开关位移走 transform，并且有过渡', () => {
    expect(sheet).toMatch(/\.switch\.on \.dot\s*\{[^}]*translateX\(18px\)/)
    expect(sheet).not.toMatch(/\.switch\.on \.dot\s*\{[^}]*left:/)
    expect(sheet).toMatch(/transition:\s*\n?\s*transform var\(--dur\)/)
  })

  it('抽屉与选项的圆角走 token', () => {
    expect(sheet).toMatch(/\.sheet\s*\{[^}]*var\(--radius-l\)/)
    expect(sheet).toMatch(/\.chips button\s*\{[^}]*var\(--radius-pill\)/)
    expect(sheet).not.toContain('999px')
  })

  it('选集抽屉没有集时给一句空态，不留空网格', () => {
    expect(sheet).toContain('class="sheet-empty"')
    expect(sheet).toContain("'还在剪辑中'")
    expect(sheet).toMatch(/v-if="episodes\.length" class="grid"/)
  })

  it('错误卡的说明文字按正文排：12px 常规字体，不再用 10px 等宽灰字', () => {
    expect(play).toMatch(/\.glass-detail\s*\{[^}]*font-size:\s*12px/)
    expect(play).toMatch(/\.glass-detail\s*\{[^}]*rgba\(255, 255, 255, 0\.62\)/)
    expect(play).not.toMatch(/\.glass-detail\s*\{[^}]*font-family:\s*ui-monospace/)
  })
})
