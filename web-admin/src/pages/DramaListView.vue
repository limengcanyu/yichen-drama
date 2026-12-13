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
import { formatTime } from '../utils/format'
import { useAdminAuthStore } from '../stores/adminAuth'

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

function categoryName(id?: number) {
  if (!id) return '—'
  return categories.value.find((c) => c.id === id)?.name ?? '—'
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
        <p class="muted">共 {{ total }} 部；上架要求至少一集转码完成，下架后前台立即不可见。</p>
      </div>
      <el-button type="primary" @click="openCreate">新建剧</el-button>
    </div>

    <div class="panel">
      <div class="toolbar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="search">
          <el-option label="草稿" :value="0" />
          <el-option label="上线" :value="1" />
          <el-option label="下线" :value="2" />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="搜剧名"
          clearable
          style="width: 220px"
          @keyup.enter="search"
          @clear="search"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" class="table">
        <el-table-column label="封面" width="80">
          <template #default="{ row }">
            <div class="cover">
              <img v-if="row.coverUrl" :src="row.coverUrl" alt="" />
              <span v-else>{{ row.title.slice(0, 1) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="剧名" min-width="180">
          <template #default="{ row }">
            <el-link type="primary" :underline="false" @click="router.push(`/dramas/${row.id}`)">
              {{ row.title }}
            </el-link>
          </template>
        </el-table-column>
        <el-table-column label="分类" width="110">
          <template #default="{ row }">{{ categoryName(row.categoryId) }}</template>
        </el-table-column>
        <el-table-column label="集数" width="100">
          <template #default="{ row }">{{ row.readyEpisodes }} / {{ row.totalEpisodes }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="dramaStatus(row.status).type" size="small">{{ dramaStatus(row.status).text }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="160">
          <template #default="{ row }">{{ formatTime(row.updatedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="260" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="router.push(`/dramas/${row.id}`)">编辑</el-button>
            <el-button link type="primary" @click="router.push(`/dramas/${row.id}/insight`)">数据</el-button>
            <el-tooltip
              v-if="canPublish(row.status)"
              :disabled="row.readyEpisodes > 0"
              content="还没有可播的分集，先上传并等转码完成"
            >
              <span>
                <el-button
                  link
                  type="success"
                  :disabled="row.readyEpisodes === 0"
                  @click="doPublish(row)"
                >
                  上架
                </el-button>
              </span>
            </el-tooltip>
            <el-button v-if="canOffline(row.status)" link type="warning" @click="doOffline(row)">下架</el-button>
            <el-button
              v-if="isSuper && row.status !== 1"
              link
              type="danger"
              @click="doDelete(row)"
            >
              删除
            </el-button>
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

.cover {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 58px;
  overflow: hidden;
  border-radius: var(--yc-radius-sm);
  background: linear-gradient(135deg, #2b2f3a, #4b5563);
  color: #fff;
  font-size: 16px;
}

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
</style>
