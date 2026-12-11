import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiError } from '../api/http'

const { useDeleteAccount, DELETE_CONFIRM_TEXT } = await import('./useDeleteAccount')

function setup(overrides: Partial<Parameters<typeof useDeleteAccount>[0]> = {}) {
  const requestCode = vi.fn(async () => ({ expireIn: 300, debugCode: '246810' }))
  const submit = vi.fn(async () => undefined)
  const onDeleted = vi.fn(async () => undefined)
  const account = useDeleteAccount({ requestCode, submit, onDeleted, ...overrides })
  return { account, requestCode, submit, onDeleted }
}

describe('useDeleteAccount', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('sendRequiresAgreement：未勾选不能发码，只给提示', async () => {
    const { account, requestCode } = setup()
    account.open()

    await account.sendCode()

    expect(requestCode).not.toHaveBeenCalled()
    expect(account.error.value).toContain('我已了解')
    expect(account.tip.value).toBe('')
  })

  it('sendFillsDebugCode：勾选后发码，本地联调自动填入', async () => {
    const { account, requestCode } = setup()
    account.open()
    account.toggleAgree()

    await account.sendCode()

    expect(requestCode).toHaveBeenCalledTimes(1)
    expect(account.code.value).toBe('246810')
    expect(account.tip.value).toContain('自动填入')
    expect(account.sending.value).toBe(false)
  })

  it('submitNeedsCode：验证码不足 4 位不能提交', async () => {
    const { account, submit } = setup()
    account.open()
    account.toggleAgree()
    account.code.value = '12'

    expect(account.canSubmit.value).toBe(false)
    await account.submit()
    expect(submit).not.toHaveBeenCalled()
  })

  it('submitPassesConfirmAndCloses：提交带确认词，成功后关弹层并回调一次', async () => {
    const { account, submit, onDeleted } = setup()
    account.open()
    account.toggleAgree()
    account.code.value = '246810'

    await account.submit()

    expect(submit).toHaveBeenCalledWith('246810', DELETE_CONFIRM_TEXT)
    expect(account.visible.value).toBe(false)
    expect(onDeleted).toHaveBeenCalledTimes(1)
    expect(account.submitting.value).toBe(false)
  })

  it('submitFailureKeepsSheet：失败保留弹层与后端文案', async () => {
    const { account, onDeleted } = setup({
      submit: vi.fn(async () => {
        throw new ApiError(20003, 400, '验证码不正确')
      })
    })
    account.open()
    account.toggleAgree()
    account.code.value = '111111'

    await account.submit()

    expect(account.visible.value).toBe(true)
    expect(account.error.value).toBe('验证码不正确')
    expect(onDeleted).not.toHaveBeenCalled()
  })

  it('submitIsSingleFlight：提交过程中不能重复提交', async () => {
    const submit = vi.fn(async () => {
      await new Promise((r) => setTimeout(r, 10))
    })
    const { account } = setup({ submit })
    account.open()
    account.toggleAgree()
    account.code.value = '246810'

    const first = account.submit()
    await account.submit()
    await first

    expect(submit).toHaveBeenCalledTimes(1)
  })

  it('cancelIgnoredWhileSubmitting：提交中不能关弹层', async () => {
    const submit = vi.fn(async () => {
      await new Promise((r) => setTimeout(r, 10))
    })
    const { account } = setup({ submit })
    account.open()
    account.toggleAgree()
    account.code.value = '246810'

    const running = account.submit()
    account.cancel()
    expect(account.visible.value).toBe(true)

    await running
  })

  it('openResetsState：再次打开时清空勾选与验证码', async () => {
    const { account } = setup()
    account.open()
    account.toggleAgree()
    account.code.value = '246810'
    account.error.value = '旧错误'

    account.cancel()
    account.open()

    expect(account.agreed.value).toBe(false)
    expect(account.code.value).toBe('')
    expect(account.error.value).toBe('')
  })
})