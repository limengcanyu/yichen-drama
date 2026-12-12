import { onBeforeUnmount, ref } from 'vue'

export interface CountdownDeps {
  /** 倒计时结束时的动作（切下一集） */
  onFire: () => void
  seconds?: number
}

/**
 * 自动连播倒计时：播完一集先给 3 秒缓冲，用户可取消。
 * 抽出来是因为「取消之后不能再跳」「重新 start 要重置」这些分支在页面里很难验证。
 */
export function useAutoplayCountdown(deps: CountdownDeps) {
  const total = deps.seconds ?? 3
  const remaining = ref(0)
  const active = ref(false)

  let timer: ReturnType<typeof setInterval> | null = null
  let fired = false

  function clear() {
    if (timer !== null) {
      clearInterval(timer)
      timer = null
    }
  }

  function start(): void {
    clear()
    fired = false
    active.value = true
    remaining.value = total
    timer = setInterval(() => {
      remaining.value -= 1
      if (remaining.value > 0) return
      clear()
      active.value = false
      if (fired) return
      fired = true
      deps.onFire()
    }, 1000)
  }

  /** 取消后 remaining 归 0，active 关闭，且不会再触发 onFire */
  function cancel(): void {
    clear()
    fired = true
    active.value = false
    remaining.value = 0
  }

  onBeforeUnmount(clear)

  return { remaining, active, total, start, cancel, dispose: clear }
}