import { computed, ref } from 'vue'
import { ApiError } from '../api/http'
import type { SmsCodeResult } from '../api/types'

export const DELETE_CONFIRM_TEXT = '注销账号'

export type DeleteAccountDeps = {
  requestCode: () => Promise<SmsCodeResult>
  submit: (code: string, confirm: string) => Promise<void>
  onDeleted: () => Promise<void> | void
}

/**
 * 注销弹层的状态机。
 *
 * 规则：勾选「我已了解后果」之前不能发码；发码与提交互斥；
 * 提交成功后只回调一次（onDeleted 负责清登录态），失败保留现场允许重试。
 */
export function useDeleteAccount(deps: DeleteAccountDeps) {
  const visible = ref(false)
  const agreed = ref(false)
  const code = ref('')
  const sending = ref(false)
  const submitting = ref(false)
  const error = ref('')
  const tip = ref('')

  const canSendCode = computed(() => agreed.value && !sending.value && !submitting.value)
  const canSubmit = computed(
    () => agreed.value && code.value.trim().length >= 4 && !sending.value && !submitting.value
  )

  function open() {
    visible.value = true
    agreed.value = false
    code.value = ''
    error.value = ''
    tip.value = ''
  }

  function cancel() {
    if (submitting.value) return
    visible.value = false
  }

  function toggleAgree() {
    agreed.value = !agreed.value
    if (agreed.value) error.value = ''
  }

  async function sendCode() {
    if (!canSendCode.value) {
      if (!agreed.value) error.value = '请先阅读并勾选「我已了解上述后果」'
      return
    }
    error.value = ''
    tip.value = ''
    sending.value = true
    try {
      const result = await deps.requestCode()
      if (result.debugCode) {
        code.value = result.debugCode
        tip.value = '本地联调：验证码已自动填入'
      } else {
        tip.value = '验证码已发送，5 分钟内有效'
      }
    } catch (e) {
      error.value = e instanceof ApiError ? e.message : '验证码发送失败'
    } finally {
      sending.value = false
    }
  }

  async function submit() {
    if (!canSubmit.value) return
    error.value = ''
    submitting.value = true
    try {
      await deps.submit(code.value.trim(), DELETE_CONFIRM_TEXT)
      visible.value = false
      await deps.onDeleted()
    } catch (e) {
      error.value = e instanceof ApiError ? e.message : '注销失败，请稍后重试'
    } finally {
      submitting.value = false
    }
  }

  return {
    visible,
    agreed,
    code,
    sending,
    submitting,
    error,
    tip,
    canSendCode,
    canSubmit,
    open,
    cancel,
    toggleAgree,
    sendCode,
    submit
  }
}