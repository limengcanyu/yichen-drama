<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import {
  createAdmin,
  listAdmins,
  resetAdminPassword,
  updateAdminRole,
  updateAdminStatus,
} from '../api/admin'
import type { AdminAccount } from '../api/types'
import { useAdminAuthStore } from '../stores/adminAuth'
import { useTableFill } from '../composables/useTableFill'
import {
  canDisable,
  checkPassword,
  checkUsername,
  disableHint,
  isSelf,
  roleLabel,
  roles,
} from '../utils/adminRules'
import { formatTime, relativeTime } from '../utils/format'

const { wrap, height } = useTableFill()
const auth = useAdminAuthStore()
const actorId = computed(() => auth.user?.id)

const query = reactive({ keyword: '', role: undefined as string | undefined, status: undefined as number | undefined, page: 1, size: 20 })
const rows = ref<AdminAccount[]>([])
const total = ref(0)
const loading = ref(false)

const createVisible = ref(false)
const createSubmitting = ref(false)
const createFormRef = ref<FormInstance>()
const createForm = reactive({ username: '', displayName: '', role: 'OPERATOR', password: '' })
const createRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    {
      validator: (_r: unknown, value: string, cb: (e?: Error) => void) =>
        cb(checkUsername(value) ? new Error(checkUsername(value)) : undefined),
      trigger: 'blur',
    },
  ],
  password: [
    { required: true, message: '请输入初始密码', trigger: 'blur' },
    {
      validator: (_r: unknown, value: string, cb: (e?: Error) => void) =>
        cb(checkPassword(value) ? new Error(checkPassword(value)) : undefined),
      trigger: 'blur',
    },
  ],
}

const resetVisible = ref(false)
const resetSubmitting = ref(false)
const resetTarget = ref<AdminAccount | null>(null)
const resetFormRef = ref<FormInstance>()
const resetForm = reactive({ password: '' })
const resetRules = {
  password: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    {
      validator: (_r: unknown, value: string, cb: (e?: Error) => void) =>
        cb(checkPassword(value) ? new Error(checkPassword(value)) : undefined),
      trigger: 'blur',
    },
  ],
}

async function load() {
  loading.value = true
  try {
    const page = await listAdmins({
      keyword: query.keyword.trim() || undefined,
      role: query.role,
      status: query.status,
      page: query.page,
      size: query.size,
    })
    rows.value = page.list
    total.value = page.total
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  query.keyword = ''
  query.role = undefined
  query.status = undefined
  query.page = 1
  load()
}

function openCreate() {
  createForm.username = ''
  createForm.displayName = ''
  createForm.role = 'OPERATOR'
  createForm.password = ''
  createVisible.value = true
}

async function submitCreate() {
  const valid = await createFormRef.value?.validate().catch(() => false)
  if (!valid) return
  createSubmitting.value = true
  try {
    await createAdmin({
      username: createForm.username.trim(),
      displayName: createForm.displayName.trim() || undefined,
      role: createForm.role,
      password: createForm.password,
    })
    createVisible.value = false
    ElMessage.success('已创建，初始密码只显示这一次，请马上告知本人')
    await load()
  } finally {
    createSubmitting.value = false
  }
}

async function doToggle(row: AdminAccount) {
  const disabling = row.status === 1
  await ElMessageBox.confirm(
    disabling
      ? `停用后「${row.displayName || row.username}」将立即无法登录，已登录的会话下次操作即失效。确定停用？`
      : `恢复「${row.displayName || row.username}」的登录权限？`,
    disabling ? '停用账号' : '启用账号',
    { type: 'warning' }
  )
  await updateAdminStatus(row.id, disabling ? 2 : 1)
  ElMessage.success(disabling ? '已停用' : '已启用')
  await load()
}

async function doRoleChange(row: AdminAccount, value: string) {
  if (value === row.role) return
  try {
    await ElMessageBox.confirm(
      `把「${row.displayName || row.username}」的角色从「${roleLabel(row.role)}」改为「${roleLabel(value)}」？`,
      '修改角色',
      { type: 'warning' }
    )
    await updateAdminRole(row.id, value)
    ElMessage.success('角色已更新，立即生效')
    await load()
  } finally {
    // 取消、或后端拒绝（比如最后一个超管）都刷新回库里的真实值
    await load()
  }
}

function openReset(row: AdminAccount) {
  resetTarget.value = row
  resetForm.password = ''
  resetVisible.value = true
}

async function submitReset() {
  const valid = await resetFormRef.value?.validate().catch(() => false)
  if (!valid || !resetTarget.value) return
  resetSubmitting.value = true
  try {
    await resetAdminPassword(resetTarget.value.id, resetForm.password)
    resetVisible.value = false
    ElMessage.success('已重置，请线下告知本人，不要发在群里')
  } finally {
    resetSubmitting.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="page page--fill">
    <div class="page-head">
      <div>
        <h2>账号管理</h2>
        <p class="muted">后台账号只有超管与运营两种角色；停用后立即失效，最后一个超管不能停用。</p>
      </div>
      <el-button type="primary" @click="openCreate">新建账号</el-button>
    </div>

    <div class="panel panel-fill">
      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="用户名或显示名"
          clearable
          style="width: 200px"
          @keyup.enter="search"
          @clear="search"
        />
        <el-select v-model="query.role" placeholder="全部角色" clearable style="width: 130px" @change="search">
          <el-option label="超管" value="SUPER_ADMIN" />
          <el-option label="运营" value="OPERATOR" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
          <el-option label="正常" :value="1" />
          <el-option label="停用" :value="2" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <div class="table-wrap" ref="wrap">
      <el-table :height="height" v-loading="loading" :data="rows">
        <el-table-column label="用户名" min-width="96">
          <template #default="{ row }">
            <span>{{ row.username }}</span>
            <el-tag v-if="isSelf(row, actorId)" size="small" type="info" class="self-tag">我</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="显示名" min-width="92">
          <template #default="{ row }">{{ row.displayName || '—' }}</template>
        </el-table-column>
        <el-table-column label="角色" min-width="108">
          <template #default="{ row }">
            <el-select
              :model-value="row.role"
              size="small"
              style="width: 96px"
              @change="(v: string) => doRoleChange(row, v)"
            >
              <el-option v-for="r in roles()" :key="r.value" :label="r.label" :value="r.value" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="66">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
              {{ row.status === 1 ? '正常' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="最近登录" min-width="102">
          <template #default="{ row }">
            <span :title="formatTime(row.lastLoginAt)">{{ relativeTime(row.lastLoginAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="152" fixed="right">
          <template #default="{ row }">
            <div class="ops">
              <el-tooltip :disabled="!disableHint(row, actorId)" :content="disableHint(row, actorId)">
                <span>
                  <el-button
                    size="small"
                    class="ops-btn"
                    :class="row.status === 1 ? 'ops-btn--danger' : 'ops-btn--ok'"
                    :disabled="row.status === 1 && !canDisable(row, actorId)"
                    @click="doToggle(row)"
                  >
                    {{ row.status === 1 ? '停用' : '启用' }}
                  </el-button>
                </span>
              </el-tooltip>
              <el-button size="small" class="ops-btn ops-btn--neutral" @click="openReset(row)">
                重置密码
              </el-button>
            </div>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="还没有账号" />
        </template>
      </el-table>
      </div>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          :page-size="query.size"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="load"
        />
      </div>
    </div>

    <el-dialog v-model="createVisible" title="新建后台账号" width="480px">
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="76px">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="createForm.username" maxlength="32" placeholder="4–32 位字母、数字或下划线" />
        </el-form-item>
        <el-form-item label="显示名">
          <el-input v-model="createForm.displayName" maxlength="32" placeholder="审计日志里显示的名字，可留空" />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="createForm.role" style="width: 100%">
            <el-option v-for="r in roles()" :key="r.value" :label="r.label" :value="r.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="初始密码" prop="password">
          <el-input v-model="createForm.password" type="password" show-password placeholder="8–64 位，含字母和数字" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="createSubmitting" @click="submitCreate">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resetVisible" title="重置密码" width="440px">
      <p class="tip">正在重置「{{ resetTarget?.displayName || resetTarget?.username }}」的密码。</p>
      <el-form ref="resetFormRef" :model="resetForm" :rules="resetRules" label-width="76px">
        <el-form-item label="新密码" prop="password">
          <el-input v-model="resetForm.password" type="password" show-password placeholder="8–64 位，含字母和数字" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resetVisible = false">取消</el-button>
        <el-button type="primary" :loading="resetSubmitting" @click="submitReset">确认重置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}

.self-tag {
  margin-left: 6px;
}

.tip {
  margin: 0 0 14px;
  font-size: 13px;
  color: var(--yc-ink-3);
}
</style>