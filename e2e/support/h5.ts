import { expect } from '@playwright/test'
import type { Page } from '@playwright/test'

/**
 * 首次进入 H5 会挡一层法务弹层（LegalGate，`localStorage.yc.legal.accepted` 没值就出现）。
 * E2E 不预置这个 key：点一次「同意并继续」本身就是一条要守的链路——这个弹层要是哪天被误删，
 * 合规验收会挂，而不是悄悄少一层。
 */
export async function dismissLegalGate(page: Page): Promise<void> {
  const gate = page.getByRole('dialog', { name: '欢迎使用易宸短剧' })
  if (await gate.isVisible().catch(() => false)) {
    await gate.getByRole('button', { name: '同意并继续' }).click()
    await expect(gate).toHaveCount(0)
  }
}