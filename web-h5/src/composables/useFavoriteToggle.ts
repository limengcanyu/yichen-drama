import { ref } from 'vue'

export interface ToggleResult {
  favorited: boolean
  total: number
}

export interface FavoriteToggleDeps {
  /** 真正的追剧/取消调用（页面里注入带 token 的 api） */
  toggle: (dramaId: number, favorite: boolean) => Promise<ToggleResult>
  isLoggedIn: () => boolean
  /** 未登录时跳登录；不在这里做自动补写 */
  requireLogin: () => void
}

function messageOf(error: unknown): string {
  const message = (error as { message?: unknown } | null)?.message
  return typeof message === 'string' && message.trim() ? message : '操作失败，请重试'
}

/**
 * 追剧按钮的状态机：乐观翻转 → 请求 → 以后端返回为准；失败回滚并给提示。
 * 抽出来是为了能脱离页面测（连点、回滚、后端纠偏这些分支都在这里）。
 */
export function useFavoriteToggle(initial: boolean, deps: FavoriteToggleDeps) {
  const favorited = ref(initial)
  const pending = ref(false)
  const hint = ref('')
  const total = ref(0)

  /** 详情接口拿到 favorited 后回填；请求进行中不覆盖，避免和乐观状态打架 */
  function sync(value: boolean) {
    if (!pending.value) favorited.value = value
  }

  function clearHint() {
    hint.value = ''
  }

  async function toggle(dramaId: number): Promise<void> {
    if (!deps.isLoggedIn()) {
      deps.requireLogin()
      return
    }
    if (pending.value) return

    const next = !favorited.value
    favorited.value = next
    pending.value = true
    hint.value = ''
    try {
      const result = await deps.toggle(dramaId, next)
      // 以后端为准：并发或后端纠偏时，界面不能和库对不上
      favorited.value = result.favorited
      total.value = result.total
    } catch (error) {
      favorited.value = !next
      hint.value = messageOf(error)
    } finally {
      pending.value = false
    }
  }

  return { favorited, pending, hint, total, sync, toggle, clearHint }
}