import { ref } from 'vue'
import type { UnlockResult } from '../api/types'

export interface UnlockDeps {
  /** 真正的解锁调用（页面里注入带 token 的 api） */
  unlock: (dramaId: number, episodeNo: number) => Promise<UnlockResult>
  /** 未登录：跳登录，不在这里发请求 */
  onLogin: () => void
}

function messageOf(error: unknown): string {
  const message = (error as { message?: unknown } | null)?.message
  return typeof message === 'string' && message.trim() ? message : '解锁失败，请重试'
}

/**
 * 解锁确认框的状态机：点「解锁本集」先弹确认（花金币必须先确认一次），
 * 确认后请求后端。免费集/已解锁后端会回 alreadyUnlocked，这里统一当成功。
 * 余额不足单独标记，页面好给「去我的金币看看」的入口。
 */
export function useUnlock(deps: UnlockDeps) {
  const confirming = ref(false)
  const pending = ref(false)
  const hint = ref('')
  const insufficient = ref(false)
  const balance = ref<number | null>(null)
  const price = ref(0)

  function ask(value: number) {
    price.value = value
    hint.value = ''
    insufficient.value = false
    confirming.value = true
  }

  function cancel() {
    if (pending.value) return
    confirming.value = false
    hint.value = ''
  }

  function syncBalance(value: number | null) {
    balance.value = value
  }

  /** 返回 true 表示现在可以播了（含本来就已解锁） */
  async function confirm(dramaId: number, episodeNo: number): Promise<boolean> {
    if (pending.value) return false
    pending.value = true
    hint.value = ''
    insufficient.value = false
    try {
      const result = await deps.unlock(dramaId, episodeNo)
      balance.value = result.balance
      confirming.value = false
      return result.unlocked
    } catch (error) {
      const status = (error as { httpStatus?: number } | null)?.httpStatus
      if (status === 401) {
        confirming.value = false
        deps.onLogin()
        return false
      }
      const code = (error as { code?: number } | null)?.code
      if (code === 40001) {
        insufficient.value = true
        hint.value = '金币不足，先去攒点金币再来'
      } else {
        hint.value = messageOf(error)
      }
      return false
    } finally {
      pending.value = false
    }
  }

  return { confirming, pending, hint, insufficient, balance, price, ask, cancel, confirm, syncBalance }
}