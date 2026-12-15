<script setup lang="ts">
import { onMounted, reactive, ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance } from 'element-plus'
import { createCollection, deleteCollection, listCollections, setCollectionStatus } from '../api/admin'
import type { AdminCollectionBrief } from '../api/types'
import { collectionStatus } from '../utils/status'
import { formatTime, relativeTime } from '../utils/format'
import { coverTone } from '../utils/cover'
import { can } from '../utils/adminRules'
import { useAdminAuthStore } from '../stores/adminAuth'
import AppIcon from '../components/AppIcon.vue'
import { useTableFill } from '../composables/useTableFill'

const router = useRouter()
const auth = useAdminAuthStore()
const canDelete = computed(() => can(auth.user?.capabilities, 'COLLECTION_DELETE'))
const { wrap, height } = useTableFill()

const query = reactive({ status: undefined as number | undefined, keyword: '', page: 1, size: 20 })
const rows = ref<AdminCollectionBrief[]>([])
const total = ref(0)
const loading = ref(false)

const dialogVisible = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ name: '', summary: '' })
const rules = {
  name: [{ required: true, message: '请输入专题名', trigger: 'blur' }],
}

async function load() {
  loading.value = true
  try {
    const page = await listCollections({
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
  form.name = ''
  form.summary = ''
  dialogVisible.value = true
}

/** 新建只建草稿：先有壳子，再进编辑页挑剧，和「新建剧」同一条路。 */
async function submitCreate() {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) return
  submitting.value = true
  try {
    const result = await createCollection({
      name: form.name.trim(),
      summary: form.summary.trim() || undefined,
    })
    dialogVisible.value = false
    ElMessage.success('已创建草稿，接着选剧')
    router.push(`/collections/${result.id}`)
  } finally {
    submitting.value = false
  }
}

async function doPublish(row: AdminCollectionBrief) {
  await ElMessageBox.confirm(`上架后观众端立即能看到「${row.name}」，确定上架？`, '上架', { type: 'warning' })
  await setCollectionStatus(row.id, 1)
  ElMessage.success('已上架')
  load()
}

async function doOffline(row: AdminCollectionBrief) {
  await ElMessageBox.confirm(`下架后观众端立即看不到「${row.name}」，成员不会丢。确定下架？`, '下架', {
    type: 'warning',
  })
  await setCollectionStatus(row.id, 0)
  ElMessage.success('已下架')
  load()
}

async function doDelete(row: AdminCollectionBrief) {
  await ElMessageBox.confirm(
    `删除会连同专题里的成员一起清掉，不可恢复。确定删除「${row.name}」？`,
    '删除专题',
    { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' },
  )
  await deleteCollection(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<template>
  <div class="page page--fill">
    <div class="page-head">
      <div>
        <h2>专题管理</h2>
        <p class="muted">共 {{ total }} 个 · 专题是按运营顺序排的一组剧，和题材是两条轴；上架后观众端才可见</p>
      </div>
      <el-button type="primary" @click="openCreate">
        <AppIcon name="plus" :size="15" class="btn-icon" />
        新建专题
      </el-button>
    </div>

    <div class="panel panel-fill">
      <div class="toolbar">
        <el-input
          v-model="query.keyword"
          placeholder="搜专题名"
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
          <el-option label="已上架" :value="1" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <div class="table-wrap" ref="wrap">
        <el-table v-loading="loading" :data="rows" class="table" row-key="id" :height="height">
          <el-table-column label="专题" min-width="186">
            <template #default="{ row }">
              <div class="collection">
                <div class="cover" :class="`cover-tone-${coverTone(row.name)}`">
                  <img v-if="row.coverUrl" :src="row.coverUrl" alt="" />
                  <span v-else>{{ row.name.slice(0, 1) }}</span>
                </div>
                <div class="meta">
                  <router-link :to="`/collections/${row.id}`" class="name">{{ row.name }}</router-link>
                  <span class="sub">{{ row.summary || '还没写一句话文案' }}</span>
                </div>
              </div>
            </template>
          </el-table-column>

          <el-table-column label="成员" width="80">
            <template #default="{ row }">
              <span v-if="row.dramaCount > 0" class="count">{{ row.dramaCount }} 部</span>
              <span v-else class="count is-empty">还没有剧</span>
            </template>
          </el-table-column>

          <el-table-column label="状态" width="82">
            <template #default="{ row }">
              <span class="status" :class="`is-${collectionStatus(row.status).type}`">
                <i />
                {{ collectionStatus(row.status).text }}
              </span>
            </template>
          </el-table-column>

          <el-table-column label="更新时间" min-width="96">
            <template #default="{ row }">
              <el-tooltip :content="formatTime(row.updatedAt)" placement="top">
                <span class="time">{{ relativeTime(row.updatedAt) }}</span>
              </el-tooltip>
            </template>
          </el-table-column>

          <el-table-column label="操作" width="236" fixed="right" align="left">
            <template #default="{ row }">
              <div class="ops">
                <el-button size="small" class="ops-btn" @click="router.push(`/collections/${row.id}`)">
                  编辑
                </el-button>
                <el-button
                  size="small"
                  class="ops-btn ops-btn--neutral"
                  @click="router.push(`/collections/${row.id}/insight`)"
                >
                  效果
                </el-button>
                <el-tooltip
                  v-if="row.status === 0"
                  :disabled="row.dramaCount > 0"
                  content="先选几部剧，空专题不能上架"
                  placement="top"
                >
                  <span>
                    <el-button
                      size="small"
                      class="ops-btn ops-btn--ok"
                      :disabled="row.dramaCount === 0"
                      @click="doPublish(row)"
                    >
                      上架
                    </el-button>
                  </span>
                </el-tooltip>
                <el-button
                  v-if="row.status === 1"
                  size="small"
                  class="ops-btn ops-btn--danger"
                  @click="doOffline(row)"
                >
                  下架
                </el-button>
                <el-button
                  v-if="canDelete"
                  size="small"
                  class="ops-btn ops-btn--danger-solid"
                  @click="doDelete(row)"
                >
                  删除
                </el-button>
              </div>
            </template>
          </el-table-column>

          <template #empty>
            <el-empty description="还没有专题，先建一个" />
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

    <el-dialog v-model="dialogVisible" title="新建专题" width="520px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="84px">
        <el-form-item label="专题名" prop="name">
          <el-input v-model="form.name" maxlength="32" show-word-limit placeholder="例如：先婚后爱" />
        </el-form-item>
        <el-form-item label="一句话">
          <el-input
            v-model="form.summary"
            maxlength="120"
            show-word-limit
            placeholder="观众在专题卡上看到的那句话"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">创建并选剧</el-button>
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

.collection {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

/* 专题卡是竖版主视觉，列表里按 3:4 缩到 40×54，比正方更容易认出是哪一组 */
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

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.meta {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.name {
  font-size: 14px;
  font-weight: 500;
  color: var(--yc-ink);
  text-decoration: none;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  transition: color 0.15s;
}

.name:hover {
  color: var(--yc-primary);
}

.sub {
  font-size: 12px;
  color: var(--yc-ink-3);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.count {
  font-size: 13px;
  color: var(--yc-ink-2);
  font-variant-numeric: tabular-nums;
}

.count.is-empty {
  font-size: 12px;
  color: var(--yc-warning, #b7791f);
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

.status.is-info i {
  background: #9aa3b2;
  box-shadow: 0 0 0 3px rgba(154, 163, 178, 0.14);
}

.time {
  font-size: 13px;
  color: var(--yc-ink-2);
  font-variant-numeric: tabular-nums;
}
</style>