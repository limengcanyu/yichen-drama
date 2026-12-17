import { expect, test } from '@playwright/test'
import { api } from '../support/api'
import { ensureBalance, viewerBalance } from '../support/auth'
import { VIEWER_PHONE } from '../support/env'
import { dismissLegalGate } from '../support/h5'

/**
 * 链路 A：观众端从「未登录」走到「解锁一集」。
 *
 * 只验到解锁成功，不验视频真的出画面（见设计稿 D-04）：播放依赖真实转码片源，
 * CI 用 `--meta-only` 起环境没有片源，而「能不能播」由集成测试与 smoke.sh 的片源探测守着。
 */

/**
 * 解锁不可逆，同一个测试号跑第二遍就找不到「未解锁的付费集」了。
 * 所以不写死某一集，而是跑前探一遍（play 接口的 locked 字段），挑第一个还没解锁的付费集。
 * 演示库这 5 个集轮完才会耗尽，正常迭代碰不到；真碰上了，报错会告诉你怎么清。
 */
const PAID_EPISODES = [
  { dramaId: 9301, title: '隐婚总裁请签字', no: 2 },
  { dramaId: 9304, title: '闪婚老公是首富', no: 2 },
  { dramaId: 9305, title: '萌宝来袭：爹地宠上天', no: 2 },
  { dramaId: 9306, title: '午夜来电', no: 2 },
  { dramaId: 9306, title: '午夜来电', no: 3 },
]

async function pickLockedEpisode(token: string) {
  for (const candidate of PAID_EPISODES) {
    const info = await api<{ locked: boolean }>('GET', `/api/v1/play/${candidate.dramaId}/episodes/${candidate.no}`, {
      token,
    })
    if (info.locked) return candidate
  }
  throw new Error('演示库里的付费集都已被这个测试号解锁过，解锁链路没法验；清掉 unlock_record 里该号的记录再跑')
}

test('新用户登录 → 首页 → 详情 → 解锁付费集，余额同步扣减', async ({ page }) => {
  // 1. 手机号 + Mock 验证码登录（验证码由后端直接回过，前端自动填入）
  await page.goto('/login')
  await dismissLegalGate(page)
  await page.getByPlaceholder('请输入手机号').fill(VIEWER_PHONE)
  await page.getByRole('button', { name: '获取验证码' }).click()
  await expect(page.getByText('验证码已自动填入')).toBeVisible()

  // 协议必须用户主动勾选，默认不勾（应用商店审核口径，见 LoginView 注释）
  await page.getByRole('checkbox', { name: '同意用户协议与隐私政策' }).click()
  await page.getByRole('button', { name: '登录 / 注册' }).click()
  await expect(page).not.toHaveURL(/\/login$/)

  // 2. 解锁要花金币：同一个号只有一次新人 60 金币，复跑时兜底充值（Mock 渠道）
  const token = await page.evaluate(() => localStorage.getItem('yc.access'))
  expect(token, '登录后 localStorage 里应该有 yc.access').toBeTruthy()
  const balanceBefore = await ensureBalance(token!, 80)
  const target = await pickLockedEpisode(token!)

  // 3. 首页 → 详情：从卡片点进去，不直接 goto URL，这样才验到「列表渲染 + 卡片跳转」这条接线
  await page.goto('/')
  await dismissLegalGate(page)
  await page.locator('article', { hasText: target.title }).first().click()
  await expect(page).toHaveURL(new RegExp(`/drama/${target.dramaId}$`))
  await expect(page.getByRole('heading', { name: '选集' })).toBeVisible()

  // 4. 第 1 集免费、第 2 集起付费：点目标付费集进播放页
  // 按顺序取第 N 个：选集按钮上的文字可能只有集号，「hasText: '2'」会误命中第 12 集或标题带 2 的那条
  await page.locator('.eps .ep').nth(target.no - 1).click()
  await expect(page).toHaveURL(new RegExp(`/play/${target.dramaId}/${target.no}$`))

  // 5. 锁定态：文案带集价，余额是真实读回来的
  const locked = page.locator('.glass').filter({ hasText: '本集需' })
  await expect(locked).toBeVisible()
  const priceText = await locked.getByText(/本集需 \d+ 金币解锁/).innerText()
  const price = Number(priceText.match(/(\d+)/)?.[1])
  expect(price, '解锁卡片上应该能读出价格').toBeGreaterThan(0)

  // 6. 解锁：卡片 → 确认框 → 确认
  await page.getByRole('button', { name: `解锁本集 · ${price} 金币` }).click()
  const dialog = page.getByRole('dialog', { name: '解锁本集' })
  await expect(dialog).toBeVisible()
  await dialog.getByRole('button', { name: '确认解锁' }).click()

  // 7. 解锁后锁定卡片必须消失（无片源时会落到「这一集暂时播不了」，那是播放侧的事）
  await expect(page.locator('.glass').filter({ hasText: '本集需' })).toHaveCount(0)
  await expect(dialog).toHaveCount(0)

  // 8. 余额按集价扣减——这是「解锁真的落库」的证据，比界面状态硬
  const balanceAfter = await viewerBalance(token!)
  expect(balanceAfter).toBe(balanceBefore - price)
})