<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { listAdmins, listAuditLogs } from '../api/admin'
import type { AdminAccount, AdminAuditLog } from '../api/types'
import { formatTime } from '../utils/format'
import { ACTIONS, TARGET_TYPES, actionText, detailParts, detailText, targetText } from '../utils/audit'
import { useTableFill } from '../composables/useTableFill'

const { wrap, height } = useTableFill()
const query = reactive({
  adminId: undefined as number | undefined,
  action: '',
  targetType: '',
  keyword: '',
  range: [] as string[],
  page: 1,
  size: 20,
})

const rows = ref<AdminAuditLog[]>([])
const total = ref(0)
const loading = ref(false)
const admins = ref<AdminAccount[]>([])

// 抽屉展示完整内容；表格里说明列会被省略
const current = ref<AdminAuditLog | null>(null)
const drawer = ref(false)

function rangeParams(range: string[]) {
  if (!range || range.length !== 2) return {}
  return { dateFrom: range[0], dateTo: range[1] }
}

async function load() {
  loading.value = true
  try {
    const page = await listAuditLogs({
      adminId: query.adminId,
      action: query.action || undefined,
      targetType: query.targetType || undefined,
      keyword: query.keyword.trim() || undefined,
      ...rangeParams(query.range),
      page: query.page,
      size: query.size,
    })
    rows.value = page.list
    total.value = page.total
  } finally {
    loading.value = false
  }
}

async function loadAdmins() {
  try {
    // 日志页只有超管能进，账号列表接口同样只对超管开放，可以直接复用
    const page = await listAdmins({ page: 1, size: 100 })
    admins.value = page.list
  } catch {
    admins.value = []
  }
}

function search() {
  query.page = 1
  load()
}

function reset() {
  query.adminId = undefined
  query.action = ''
  query.targetType = ''
  query.keyword = ''
  query.range = []
  query.page = 1
  load()
}

function openDetail(row: AdminAuditLog) {
  current.value = row
  drawer.value = true
}

onMounted(() => {
  load()
  loadAdmins()
})
</script>

<template>
  <div class="page page--fill">
    <div class="page-head">
      <div>
        <h2>操作日志</h2>
        <p class="muted">只追加、不可修改；记录的是动作成功之后的结果，失败的操作不留痕。</p>
      </div>
    </div>

    <div class="panel panel-fill">
      <div class="toolbar">
        <el-select v-model="query.adminId" placeholder="全部操作人" clearable filterable style="width: 150px">
          <el-option
            v-for="a in admins"
            :key="a.id"
            :label="a.displayName || a.username"
            :value="a.id"
          />
        </el-select>
        <el-select v-model="query.action" placeholder="全部动作" clearable style="width: 140px">
          <el-option v-for="a in ACTIONS" :key="a.value" :label="a.label" :value="a.value" />
        </el-select>
        <el-select v-model="query.targetType" placeholder="全部对象" clearable style="width: 110px">
          <el-option v-for="t in TARGET_TYPES" :key="t.value" :label="t.label" :value="t.value" />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="说明 / 对象 / 操作人"
          clearable
          style="width: 170px"
          @keyup.enter="search"
        />
        <el-date-picker
          v-model="query.range"
          type="daterange"
          value-format="YYYY-MM-DD"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          style="width: 230px"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
      </div>

      <div class="table-wrap" ref="wrap">
      <el-table
        :height="height"
        v-loading="loading"
        :data="rows"
        row-class-name="clickable"
        @row-click="openDetail"
      >
        <el-table-column label="时间" min-width="132">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column prop="adminName" label="操作人" min-width="90" show-overflow-tooltip />
        <el-table-column label="动作" min-width="96">
          <template #default="{ row }">
            <el-tag disable-transitions>{{ actionText(row) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="对象" min-width="96">
          <template #default="{ row }">{{ targetText(row) }}</template>
        </el-table-column>
        <el-table-column label="说明" min-width="190">
          <template #default="{ row }">
            <span class="note" :title="detailText(row)">{{ detailText(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="来源 IP" min-width="110">
          <template #default="{ row }">
            <!-- 本地回环是 0:0:0:0:0:0:0:1，不压成一行会折成两行把行高顶起来 -->
            <span class="ip" :title="row.ip">{{ row.ip }}</span>
          </template>
        </el-table-column>
        <template #empty>
          <el-empty description="没有符合条件的操作记录" />
        </template>
      </el-table>
      </div>

      <el-pagination
        class="pager"
        layout="total, prev, pager, next, sizes"
        :total="total"
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :page-sizes="[10, 20, 50]"
        @current-change="load"
        @size-change="search"
      />
    </div>

    <el-drawer v-model="drawer" title="操作详情" size="420px">
      <el-descriptions v-if="current" :column="1" border>
        <el-descriptions-item label="时间">{{ formatTime(current.createdAt) }}</el-descriptions-item>
        <el-descriptions-item label="操作人">
          {{ current.adminName }}（{{ current.adminId }}）
        </el-descriptions-item>
        <el-descriptions-item label="动作">
          {{ actionText(current) }}
          <span class="muted">（{{ current.action }}）</span>
        </el-descriptions-item>
        <el-descriptions-item label="对象">
          {{ targetText(current) }}
          <span class="muted">（{{ current.targetType || '未标注' }}）</span>
        </el-descriptions-item>
        <el-descriptions-item label="来源 IP">{{ current.ip || '-' }}</el-descriptions-item>
        <el-descriptions-item label="说明">
          <div v-if="detailParts(current).length" class="parts">
            <p v-for="(part, i) in detailParts(current)" :key="i">
              <span class="muted">{{ part.label }}：</span>{{ part.value }}
            </p>
          </div>
          <span v-else>-</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<style scoped>
/* 审计说明常带路径，两行截断比一行省略号能多看出半条信息 */
.ip {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
  font-size: 12px;
}

.note {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  font-size: 12px;
  line-height: 1.5;
  color: var(--yc-ink-2);
}

.clickable :deep(td) {
  cursor: pointer;
}

.parts p {
  margin: 0 0 4px;
  word-break: break-all;
}

.parts p:last-child {
  margin-bottom: 0;
}
</style>