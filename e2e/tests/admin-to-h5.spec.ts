import { expect, test } from '@playwright/test'
import { adminLogin } from '../support/auth'
import { cleanupAll } from '../support/cleanup'
import { E2E_PREFIX, H5, PUBLISHED_DRAMA_TITLE } from '../support/env'
import { dismissLegalGate } from '../support/h5'

/**
 * 链路 B：后台建内容 → 观众端看得见。
 *
 * 这里刻意不建「能上架的新剧」：上架要求至少一集转码完成，E2E 转一集要多 30 秒，
 * 而「上架」这条状态机已经被集成测试钉住了。所以新剧只建到草稿（验「建得出来、出现在列表」），
 * 专题的上架验「编排 → 观众端入口」这一段接线。
 */
const DRAMA_TITLE = `${E2E_PREFIX}测试剧`
const COLLECTION_NAME = `${E2E_PREFIX}测试专题`

test.describe('后台建剧建专题，观众端出现入口', () => {
  // 一条用例串了后台建剧、建专题、上架、再到 H5 验入口，跨两个前端，30s 不够
  test.setTimeout(90_000)

  let superToken = ''

  test.beforeAll(async () => {
    const session = await adminLogin()
    superToken = session.token
    // 上一次中断留下的残留先清掉：演示库是要给人看的
    await cleanupAll(superToken)
  })

  test.afterAll(async () => {
    if (superToken) await cleanupAll(superToken)
  })

  test.beforeEach(async ({ page }) => {
    // 直接注入登录态：后台登录 UI 的细节由 capability 用例里的一条覆盖，这里不重复点
    const session = await adminLogin()
    await page.addInitScript(
      ([token, user]) => {
        localStorage.setItem('yc.admin.token', token)
        localStorage.setItem('yc.admin.user', user)
      },
      [
        session.token,
        JSON.stringify({
          id: session.id,
          username: session.username,
          displayName: 'E2E',
          role: session.role,
          capabilities: session.capabilities,
        }),
      ]
    )
  })

  test('新建草稿剧 → 出现在列表；建专题并上架 → H5 首页出现入口', async ({ page }) => {
    // 1. 建剧
    await page.goto('/dramas')
    await expect(page.getByRole('heading', { name: '剧集管理' })).toBeVisible()
    await page.getByRole('button', { name: '新建剧' }).click()

    const createDrama = page.getByRole('dialog', { name: '新建剧' })
    await createDrama.getByPlaceholder('例如：隐婚总裁请签字').fill(DRAMA_TITLE)
    await createDrama.getByRole('button', { name: '创建' }).click()

    // 建成后直接进编辑页（草稿），这是产品设计的路径：先有壳子再补封面与分集
    await expect(page).toHaveURL(/\/dramas\/\d+$/)
    await expect(page.getByRole('textbox', { name: '* 剧名' })).toHaveValue(DRAMA_TITLE)
    await expect(page.getByText('草稿', { exact: true })).toBeVisible()

    // 2. 回到列表确认它真的在库里（不是只改了前端状态）
    await page.goto('/dramas')
    await page.getByPlaceholder('搜剧名').fill(DRAMA_TITLE)
    await page.getByRole('button', { name: '查询' }).click()
    await expect(page.getByText(DRAMA_TITLE, { exact: true }).first()).toBeVisible()

    // 3. 建专题
    await page.goto('/collections')
    await page.getByRole('button', { name: '新建专题' }).click()
    const createCollection = page.getByRole('dialog', { name: '新建专题' })
    await createCollection.getByPlaceholder('例如：先婚后爱').fill(COLLECTION_NAME)
    await createCollection.getByRole('button', { name: '创建并选剧' }).click()
    await expect(page).toHaveURL(/\/collections\/\d+$/)

    // 4. 加成员：只列已上线的剧，所以拿演示库里的 9302
    await page.getByRole('button', { name: '添加剧集' }).click()
    const addDialog = page.getByRole('dialog', { name: '添加剧集' })
    // Element Plus 的 checkbox 是真 input 藏起来、视觉外壳在前，check() 会因为不可见而卡住，
    // 所以点整行（label），这也是用户的真实动作
    await addDialog.locator('label.candidate', { hasText: PUBLISHED_DRAMA_TITLE }).click()
    await addDialog.getByRole('button', { name: /^添加 1$/ }).click()
    await expect(page.locator('.row-title', { hasText: PUBLISHED_DRAMA_TITLE })).toBeVisible()

    // 5. 上架（空专题不能上架，所以必须先有成员）
    //    上架前先去观众端看一眼：草稿专题不能露出来，这是上架状态机的意义所在
    await page.goto(`${H5}/`)
    await dismissLegalGate(page)
    await expect(page.getByText(COLLECTION_NAME, { exact: true })).toHaveCount(0)

    await page.goto('/collections')
    await page.getByPlaceholder('搜专题名').fill(COLLECTION_NAME)
    await page.getByText(COLLECTION_NAME, { exact: true }).first().click()
    await expect(page).toHaveURL(/\/collections\/\d+$/)
    await page.getByRole('button', { name: '上架' }).click()
    await page.getByRole('button', { name: '确定' }).click()
    await expect(page.locator('.status', { hasText: '已上架' })).toBeVisible()

    // 6. 观众端：首页专题带出现入口，点进去看到成员剧
    await page.goto(`${H5}/`)
    await dismissLegalGate(page)
    await expect(page.getByText(COLLECTION_NAME, { exact: true })).toBeVisible()
    await page.getByText(COLLECTION_NAME, { exact: true }).click()
    await expect(page).toHaveURL(/\/collection\/\d+$/)
    await expect(page.getByText(PUBLISHED_DRAMA_TITLE).first()).toBeVisible()
  })
})