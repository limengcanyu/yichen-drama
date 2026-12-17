import { api, listAll } from './api'
import { disableAdmin } from './auth'
import { E2E_PREFIX } from './env'

/**
 * 按 `E2E-` 前缀扫尾。跑前跑后各调一次：
 * 跑前是为了清掉上一次中断留下的残留（用例失败时 afterAll 也会跑，但进程被 kill 就不会）；
 * 跑后是为了让演示库回到干净状态——这个库是要给人看的，不能越跑越多测试剧。
 *
 * 删除允许失败：剧一旦被人解锁过，后端会拒绝删除（只能下架，见 ContentDeleteService）。
 * 这时候忽略错误、继续删下一个，比整条清理链断掉强。
 */
export async function cleanupDramas(token: string): Promise<{ removed: number; kept: number }> {
  const dramas = await listAll<{ id: number; title: string }>(
    `/api/v1/admin/dramas?keyword=${encodeURIComponent(E2E_PREFIX)}`,
    token
  )
  let removed = 0
  let kept = 0
  for (const drama of dramas.filter((d) => d.title.startsWith(E2E_PREFIX))) {
    try {
      await api('DELETE', `/api/v1/admin/dramas/${drama.id}`, { token })
      removed += 1
    } catch {
      kept += 1
    }
  }
  return { removed, kept }
}

export async function cleanupCollections(token: string): Promise<{ removed: number; kept: number }> {
  const collections = await listAll<{ id: number; name: string }>(
    `/api/v1/admin/collections?keyword=${encodeURIComponent(E2E_PREFIX)}`,
    token
  )
  let removed = 0
  let kept = 0
  for (const collection of collections.filter((c) => c.name.startsWith(E2E_PREFIX))) {
    try {
      await api('DELETE', `/api/v1/admin/collections/${collection.id}`, { token })
      removed += 1
    } catch {
      kept += 1
    }
  }
  return { removed, kept }
}

/** 停用本次运行创建的运营账号（不物理删：审计日志里还要能对上是谁） */
export async function cleanupOperators(token: string): Promise<number> {
  const admins = await listAll<{ id: number; username: string; status: number }>(
    '/api/v1/admin/admins?keyword=e2e_ops_',
    token
  )
  let disabled = 0
  for (const admin of admins.filter((a) => a.username.startsWith('e2e_ops_') && a.status === 1)) {
    try {
      await disableAdmin(token, admin.id)
      disabled += 1
    } catch {
      // 已经被停用或已被删，忽略
    }
  }
  return disabled
}

export async function cleanupAll(token: string): Promise<void> {
  await cleanupCollections(token)
  await cleanupDramas(token)
  await cleanupOperators(token)
}