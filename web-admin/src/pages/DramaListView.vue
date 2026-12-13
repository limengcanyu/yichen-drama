<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import {
  createDrama,
  deleteDrama,
  fetchCategories,
  listDramas,
  offlineDrama,
  publishDrama,
} from '../api/admin'
import type { Category, DramaBrief } from '../api/types'
import { canOffline, canPublish, dramaStatus } from '../utils/status'
import { formatTime, relativeTime } from '../utils/format'
import { useAdminAuthStore } from '../stores/adminAuth'
import AppIcon from '../components/AppIcon.vue'

const router = useRouter()
const auth = useAdminAuthStore()
const isSuper = computed(() => auth.user?.role === 'SUPER_ADMIN')

const query = reactive({ status: undefined as number | undefined, keyword: '', page: 1, size: 20 })
const rows = ref<DramaBrief[]>([])
const total = ref(0)
const loading = ref(false)
const categories = ref<Category[]>([])

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ title: '', subtitle: '', categoryId: undefined as number | undefined, description: '' })
const rules = {
  title: [{ required: true, message: '请输入剧名', trigger: 'blur' }],
}

interface RowCommand {
  cmd: 'insight' | 'publish' | 'offline' | 'delete'
  row: DramaBrief
}

const COVER_TONES = ['a', 'b', 'c', 'd', 'e'] as const

/** 没有封面的剧按标题取一个固定色调，同一部剧每次进来颜色一致。 */
function coverTone(title: string) {
  let hash = 0
  for (let i = 0; i < title.length; i += 1) hash = (hash * 31 + title.charCodeAt(i)) % 10007
  return COVER_TONES[hash % COVER_TONES.length]
}

function categoryName(id?: number) {
  if (!id) return '未分类'
  return categories.value.find((c) => c.id === id)?.name ?? '未分类'
}

/** 可播分集占比，给列表里的细进度条用。 */
function readyPct(row: DramaBrief) {
  if (!row.totalEpisodes) return '0%'
  const pct = Math.min(100, Math.round((row.readyEpisodes / row.totalEpisodes) * 100))
  return `${pct}%`
}

async function load() {
  loading.value = true
  try {
    const page = await listDramas({
      status: query.status,
      keyword: query.keyword.trim() || undefined,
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
  query.status = undefined
  query.keyword = ''
  query.page = 1
  load()
}

function openCreate() {
  form.title = ''
  form.subtitle = ''
  form.categoryId = undefined
  form.description = ''
  dialogVisible.value = true
}

async function submitCreate() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const result = await createDrama({
      title: form.title.trim(),
      subtitle: form.subtitle.trim() || undefined,
      categoryId: form.categoryId ?? null,
      description: form.description.trim() || undefined,
    })
    dialogVisible.value = false
    ElMessage.success('已创建草稿，接着补封面和分集')
    router.push(`/dramas/${result.id}`)
  } finally {
    submitting.value = false
  }
}

async function doPublish(row: DramaBrief) {
  await ElMessageBox.confirm(`确定上架《${row.title}》？`, '上架', { type: 'warning' })
  await publishDrama(row.id)
  ElMessage.success('已上架')
  load()
}

async function doOffline(row: DramaBrief) {
  await ElMessageBox.confirm(`下架后前台立即不可见，确定下架《${row.title}》？`, '下架', { type: 'warning' })
  await offlineDrama(row.id)
  ElMessage.success('已下架')
  load()
}

async function doDelete(row: DramaBrief) {
  await ElMessageBox.confirm(
    `删除会一并清掉分集、转码任务、观看进度与存储文件，不可恢复。已有用户解锁过的剧会被拒绝（只能下架）。确定删除《${row.title}》？`,
    '删除剧',
    { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' },
  )
  await deleteDrama(row.id)
  ElMessage.success('已删除')
  load()
}

function onCommand({ cmd, row }: RowCommand) {
  if (cmd === 'insight') router.push(`/dramas/${row.id}/insight`)
  else if (cmd === 'publish') doPublish(row)
  else if (cmd === 'offline') doOffline(row)
  else if (cmd === 'delete') doDelete(row)
}

onMounted(async () => {
  fetchCategories().then((list) => (categories.value = list)).catch(() => undefined)
  await load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>剧集管理</h2>
        <p class="muted">共 {{ total }} 部 · 上架要求至少一集转码完成，下架后前台立即不可见</p>
      </div>
      <el-button type="primary" @click="openCreate">
        <AppIcon name="plus" :size="15" class="btn-icon" />
        新建剧
      </el-button>
    </div>

    <div class="panel">
      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="搜剧名"
          clearable
          class="search"
          @keyup.enter="search"
          @clear="search"
        >
          <template #prefix>
            <AppIcon name="search" :size="15" />
          </template>
        </el-input>
        <el-select v-model="query.status" placeholder="全部状态" clearable class="status-select" @change="search">
          <el-option label="草稿" :value="0" />
          <el-option label="上线" :value="1" />
          <el-option label="下线" :value="2" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" class="table" row-key="id">
        <el-table-column label="剧集" min-width="280">
          <template #default="{ row }">
            <div class="drama">
              <div class="cover" :class="`cover-${coverTone(row.title)}`">
                <img v-if="row.coverUrl" :src="row.coverUrl" alt="" />
                <span v-else>{{ row.title.slice(0, 1) }}</span>
              </div>
              <div class="drama-meta">
                <router-link :to="`/dramas/${row.id}`" class="drama-title">{{ row.title }}</router-link>
                <span class="drama-sub">
                  {{ categoryName(row.categoryId) }}<template v-if="row.subtitle"> · {{ row.subtitle }}</template>
                </span>
              </div>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="分集" width="160">
          <template #default="{ row }">
            <div class="eps">
              <span class="eps-num"><b>{{ row.readyEpisodes }}</b> / {{ row.totalEpisodes }} 集</span>
              <span class="bar">
                <i
                  :style="{ width: readyPct(row) }"
                  :class="{ done: row.totalEpisodes > 0 && row.readyEpisodes >= row.totalEpisodes }"
                />
              </span>
            </div>
          </template>
        </el-table-column>

        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <span class="status" :class="`is-${dramaStatus(row.status).type}`">
              <i />
              {{ dramaStatus(row.status).text }}
            </span>
          </template>
        </el-table-column>

        <el-table-column label="更新时间" width="130">
          <template #default="{ row }">
            <el-tooltip :content="formatTime(row.updatedAt)" placement="top">
              <span class="time">{{ relativeTime(row.updatedAt) }}</span>
            </el-tooltip>
          </template>
        </el-table-column>

        <el-table-column label="操作" width="150" fixed="right" align="right">
          <template #default="{ row }">
            <div class="ops">
              <el-button size="small" plain @click="router.push(`/dramas/${row.id}`)">编辑</el-button>
              <el-dropdown trigger="click" @command="onCommand">
                <button class="more" type="button" aria-label="更多操作">
                  <AppIcon name="dots" :size="16" />
                </button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item :command="{ cmd: 'insight', row }">查看数据</el-dropdown-item>
                    <el-dropdown-item
                      v-if="canPublish(row.status)"
                      :command="{ cmd: 'publish', row }"
                      :disabled="row.readyEpisodes === 0"
                    >
                      上架
                    </el-dropdown-item>
                    <el-dropdown-item v-if="canOffline(row.status)" :command="{ cmd: 'offline', row }">
                      下架
                    </el-dropdown-item>
                    <el-dropdown-item
                      v-if="isSuper && row.status !== 1"
                      :command="{ cmd: 'delete', row }"
                      divided
                    >
                      删除
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </div>
          </template>
        </el-table-column>

        <template #empty>
          <el-empty description="还没有剧，先新建一部" />
        </template>
      </el-table>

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

    <el-dialog v-model="dialogVisible" title="新建剧" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="72px">
        <el-form-item label="剧名" prop="title">
          <el-input v-model="form.title" maxlength="64" show-word-limit placeholder="例如：隐婚总裁请签字" />
        </el-form-item>
        <el-form-item label="卖点">
          <el-input v-model="form.subtitle" maxlength="128" show-word-limit placeholder="一句话卖点" />
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="form.categoryId" placeholder="选择分类" clearable style="width: 100%">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="form.description" type="textarea" :rows="4" maxlength="2000" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">创建</el-button>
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

.search {
  width: 240px;
}

.status-select {
  width: 130px;
}

.btn-icon {
  margin-right: 6px;
}

.drama {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.cover {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 54px;
  flex: none;
  overflow: hidden;
  border-radius: var(--yc-radius-sm);
  background: linear-gradient(150deg, #2b303c, #4b5563);
  color: rgba(255, 255, 255, 0.85);
  font-size: 15px;
}

.cover-a {
  background: linear-gradient(150deg, #2b303c, #4b5563);
}

.cover-b {
  background: linear-gradient(150deg, #382f45, #6a4f78);
}

.cover-c {
  background: linear-gradient(150deg, #2c3944, #49626f);
}

.cover-d {
  background: linear-gradient(150deg, #42362f, #785a45);
}

.cover-e {
  background: linear-gradient(150deg, #2c3933, #4c6a58);
}

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.drama-meta {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.drama-title {
  font-size: 14px;
  font-weight: 500;
  color: var(--yc-ink);
  text-decoration: none;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.15s;
}

.drama-title:hover {
  color: var(--yc-primary);
}

.drama-sub {
  font-size: 12px;
  color: var(--yc-ink-3);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.eps {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.eps-num {
  font-size: 12px;
  color: var(--yc-ink-3);
  font-variant-numeric: tabular-nums;
}

.eps-num b {
  font-size: 13px;
  font-weight: 600;
  color: var(--yc-ink);
}

.bar {
  width: 56px;
  height: 4px;
  border-radius: 2px;
  background: var(--yc-border);
  overflow: hidden;
}

.bar i {
  display: block;
  height: 100%;
  border-radius: 2px;
  background: var(--yc-primary);
}

.bar i.done {
  background: var(--yc-success);
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--yc-ink-2);
}

.status i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--yc-ink-3);
}

.status.is-success i {
  background: var(--yc-success);
  box-shadow: 0 0 0 3px rgba(31, 157, 85, 0.12);
}

.status.is-danger i {
  background: var(--yc-danger);
  box-shadow: 0 0 0 3px rgba(214, 69, 69, 0.12);
}

.status.is-info i {
  background: #9aa3b2;
  box-shadow: 0 0 0 3px rgba(154, 163, 178, 0.14);
}

.time {
  font-size: 13px;
  color: var(--yc-ink-2);
  font-variant-numeric: tabular-nums;
}

.ops {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.more {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 1px solid transparent;
  border-radius: var(--yc-radius-sm);
  background: transparent;
  color: var(--yc-ink-3);
  cursor: pointer;
  transition:
    background 0.15s,
    color 0.15s;
}

.more:hover {
  background: var(--yc-surface-2);
  color: var(--yc-ink);
}
</style>