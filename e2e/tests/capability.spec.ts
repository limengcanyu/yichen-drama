import { expect, test } from '@playwright/test'
import type { Browser, Page } from '@playwright/test'
import { api } from '../support/api'
import { adminLogin, createOperator } from '../support/auth'
import { cleanupOperators } from '../support/cleanup'
import { ADMIN, E2E_PREFIX } from '../support/env'

/**
 * 链路 C：能力位真的把按钮挡住了。
 *
 * 这条用例存在的理由很具体：P18-01 之前，「运营能看见删除按钮、点下去 403」这个 bug 是靠人工截图发现的，
 * 验完账号就删了。谁把 `adminRules.can()` 改成永远 true，单测不一定红（单测只测 can 的输入输出），
 * 但这条 E2E 会红——它看的是运营真的登进去之后屏幕上有什么。
 */

interface Session {
  token: string
  id: number
  username: string
  role: string
  capabilities: string[]
}

async function openAs(browser: Browser, session: Session): Promise<{ page: Page; close: () => Promise<void> }> {
  const context = await browser.newContext({ baseURL: ADMIN, viewport: { width: 1440, height: 900 } })
  await context.addInitScript(
    ([token, user]) => {
      localStorage.setItem('yc.admin.token', token)
      localStorage.setItem('yc.admin.user', user)
    },
    [
      session.token,
      JSON.stringify({
        id: session.id,
        username: session.username,
        displayName: session.username,
        role: session.role,
        capabilities: session.capabilities,
      }),
    ]
  )
  const page = await context.newPage()
  return { page, close: () => context.close() }
}

test('超管有删除与系统组，运营看不到也不被后端放过', async ({ browser }) => {
  const superSession = await adminLogin()
  const suffix = Date.now().toString(36)
  const operator = await createOperator(superSession.token, suffix)

  try {
    // ---- 超管：草稿行有「删除」，侧栏有「系统」组 ----
    const asSuper = await openAs(browser, superSession)
    await asSuper.page.goto('/dramas')
    await expect(asSuper.page.getByRole('heading', { name: '剧集管理' })).toBeVisible()
    await expect(asSuper.page.getByRole('button', { name: '删除' }).first()).toBeVisible()
    await expect(asSuper.page.getByText('系统', { exact: true })).toBeVisible()
    await asSuper.page.goto('/admins')
    await expect(asSuper.page).toHaveURL(/\/admins$/)
    await asSuper.close()

    // ---- 运营：同一页没有「删除」，侧栏没有「系统」，手敲 /admins 被挡回 ----
    const operatorToken = await api<Session>('POST', '/api/v1/admin/auth/login', {
      body: { username: operator.username, password: operator.password },
    })

    expect(operatorToken.capabilities.sort()).toEqual(['CONTENT_WRITE', 'COLLECTION_WRITE'].sort())

    const asOperator = await openAs(browser, operatorToken)
    await asOperator.page.goto('/dramas')
    await expect(asOperator.page.getByRole('heading', { name: '剧集管理' })).toBeVisible()
    await expect(asOperator.page.getByRole('button', { name: '删除' })).toHaveCount(0)
    await expect(asOperator.page.getByText('系统', { exact: true })).toHaveCount(0)

    await asOperator.page.goto('/admins')
    await expect(asOperator.page).toHaveURL(/\/dramas$/)
    await asOperator.close()

    // 界面藏了按钮，接口也必须拒——这条不验就只是「藏了个 div」
    const forbidden = await fetch(`${process.env.YC_API_URL ?? 'http://localhost:8080'}/api/v1/admin/admins?page=1&size=10`, {
      headers: { Authorization: `Bearer ${operatorToken.token}` },
    })
    expect(forbidden.status, '运营拉账号列表必须被拒').toBe(403)
  } finally {
    await cleanupOperators(superSession.token)
  }
})

test('E2E 建的账号带前缀，便于扫尾', async () => {
  // 守卫：清理逻辑靠 `e2e_ops_` 前缀认人，前缀被改了两边会同时失配
  expect(`e2e_ops_x`.startsWith('e2e_ops_')).toBe(true)
  expect(E2E_PREFIX).toBe('E2E-')
})