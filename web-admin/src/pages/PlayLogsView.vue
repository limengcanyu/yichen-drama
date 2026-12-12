<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { exportPlayLogs, listDramas, listPlayLogs } from '../api/admin'
import type { AdminPlayLog, DramaBrief } from '../api/types'
import { formatTime } from '../utils/format'
import {
  clampRange,
  recentRange,
  secLabel,
  toQuery,
  todayStr,
  validateRange,
  type DateRange,
} from '../utils/playLogQuery'

const filters = reactive({
  dramaId: undefined as number | undefined,
  uid: undefined as number | undefined,
  finished: undefined as number | undefined,
  range: recentRange() as DateRange,
})
const page = ref(1)
const size = ref(20)
const rows = ref<AdminPlayLog[]>([])
const total = ref(0)
const loading = ref(false)
const exporting = ref(false)
const dramas = ref<DramaBrief[]>([])

const today = todayStr()

const queryParams = computed(() =>
  toQuery({
    dramaId: filters.dramaId,
    uid: filters.uid,
    finished: filters.finished,
    range: filters.range,
  }),
)

function disabledDate(date: Date) {
  return todayStr(date) > today
}

async function loadDramas() {
  try {
    const result = await listDramas({ page: 1, size: 100 })
    dramas.value = result.list
  } catch {
    // 剧列表拿不到不影响按 uid / 日期查，下拉留空即可
    dramas.value = []
  }
}

async function load() {
  const error = validateRange(filters.range)
  if (error) {
    ElMessage.warning(error)
    return
  }
  filters.range = clampRange(filters.range)
  loading.value = true
  try {
    const result = await listPlayLogs({ ...queryParams.value, page: page.value, size: size.value })
    rows.value = result.list
    total.value = result.total
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  void load()
}

function reset() {
  filters.dramaId = undefined
  filters.uid = undefined
  filters.finished = undefined
  filters.range = recentRange()
  page.value = 1
  void load()
}

async function download() {
  const error = validateRange(filters.range)
  if (error) {
    ElMessage.warning(error)
    return
  }
  exporting.value = true
  try {
    const { blob, filename } = await exportPlayLogs(queryParams.value)
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = filename
    link.click()
    URL.revokeObjectURL(url)
    ElMessage.success(`已导出 ${filename}`)
  } catch {
    // 失败文案已由请求层弹出（含「结果超过 1 万行」这种后端提示）
  } finally {
    exporting.value = false
  }
}

function userCell(row: AdminPlayLog) {
  return row.phone ? `${row.phone}（${row.uid}）` : `#${row.uid}（已注销）`
}

function onSizeChange() {
  page.value = 1
  void load()
}

onMounted(() => {
  void loadDramas()
  void load()
})
</script>

<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2>播放明细</h2>
        <p class="muted">
          一行 = 一次播放会话（同一用户同一集 30 分钟内连续上报算一次）。日期范围必填，最长 92 天；导出最多 1 万行。
        </p>
      </div>
    </div>

    <div class="toolbar">
      <el-select
        v-model="filters.dramaId"
        placeholder="全部剧集"
        clearable
        filterable
        style="width: 220px"
      >
        <el-option v-for="item in dramas" :key="item.id" :label="item.title" :value="item.id" />
      </el-select>
      <el-input
        v-model.number="filters.uid"
        placeholder="用户 ID"
        clearable
        style="width: 140px"
        @keyup.enter="search"
      />
      <el-select v-model="filters.finished" placeholder="全部完播状态" clearable style="width: 150px">
        <el-option label="已完播" :value="1" />
        <el-option label="未完成" :value="0" />
      </el-select>
      <el-date-picker
        v-model="filters.range"
        type="daterange"
        value-format="YYYY-MM-DD"
        :disabled-date="disabledDate"
        :clearable="false"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        style="width: 260px"
      />
      <el-button type="primary" @click="search">查询</el-button>
      <el-button @click="reset">重置</el-button>
      <el-button :loading="exporting" @click="download">导出 CSV</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe empty-text="该范围内没有播放记录">
      <el-table-column label="开始时间" width="170">
        <template #default="{ row }">{{ formatTime(row.startedAt) }}</template>
      </el-table-column>
      <el-table-column label="剧名 / 集" min-width="240">
        <template #default="{ row }">
          <span>{{ row.dramaTitle }}</span>
          <span class="ep">第 {{ row.episodeNo }} 集</span>
        </template>
      </el-table-column>
      <el-table-column label="用户" min-width="180">
        <template #default="{ row }">{{ userCell(row) }}</template>
      </el-table-column>
      <el-table-column label="播放位置 / 时长" width="170" align="right">
        <template #default="{ row }">
          <span class="mono">{{ secLabel(row.maxPositionSec) }} / {{ secLabel(row.durationSec) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="完播" width="90" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.finished" size="small" type="success">完播</el-tag>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column label="最近上报" width="170">
        <template #default="{ row }">{{ formatTime(row.lastAt) }}</template>
      </el-table-column>
    </el-table>

    <el-pagination
      class="pager"
      layout="total, prev, pager, next, sizes"
      :total="total"
      v-model:current-page="page"
      v-model:page-size="size"
      :page-sizes="[20, 50, 100]"
      @current-change="load"
      @size-change="onSizeChange"
    />
  </div>
</template>

<style scoped>
.page {
  padding: 20px 24px;
}

.page-head h2 {
  margin: 0 0 4px;
  font-size: 20px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.toolbar .el-button + .el-button {
  margin-left: 0;
}

.pager {
  margin-top: 14px;
  justify-content: flex-end;
}

.ep {
  margin-left: 8px;
  color: #8a8f99;
  font-size: 12px;
}

.mono {
  font-variant-numeric: tabular-nums;
}
</style>