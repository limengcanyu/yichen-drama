<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  exportPlayLogs,
  getPartitionStatus,
  getPlayLogArchives,
  listDramas,
  listPlayLogs,
  repairPartitions,
} from '../api/admin'
import type { AdminPartition, AdminPlayLog, AdminPlayLogArchive, DramaBrief } from '../api/types'
import { can } from '../utils/adminRules'
import { useTableFill } from '../composables/useTableFill'
import { formatTime } from '../utils/format'
import { useAdminAuthStore } from '../stores/adminAuth'
import {
  clampRange,
  recentRange,
  secLabel,
  toQuery,
  todayStr,
  validateRange,
  type DateRange,
} from '../utils/playLogQuery'

const { wrap, height } = useTableFill()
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
const partition = ref<AdminPartition | null>(null)
const archives = ref<AdminPlayLogArchive[]>([])
const repairing = ref(false)

const auth = useAdminAuthStore()
const canRepair = computed(() => can(auth.user?.capabilities, 'PARTITION_MAINTAIN'))

const today = todayStr()

/** 「预建至」= 已存在的月分区里最大的那个；只用来给运维一个直观的时间点。 */
const builtUntil = computed(() => {
  const months = (partition.value?.existing ?? []).filter((name) => /^p\d{6}$/.test(name)).sort()
  const last = months[months.length - 1]
  return last ? `${last.slice(1, 5)}-${last.slice(5, 7)}` : '—'
})

/** 最近一条成功归档；只在有记录时显示，避免空状态占位置 */
const lastArchive = computed(() => archives.value.find((row) => row.status === 'SUCCEEDED') ?? null)

/** 最新一次归档失败，且同月还没有成功记录——这时分区是被刻意留下的 */
const archiveFailure = computed(() => {
  const latest = archives.value[0]
  if (!latest || latest.status !== 'FAILED') return null
  const recovered = archives.value.some(
    (row) => row.month === latest.month && row.status === 'SUCCEEDED',
  )
  return recovered ? null : latest
})

function formatCount(n: number) {
  return n.toLocaleString('zh-CN')
}

const partitionProblem = computed(() => {
  const status = partition.value
  if (!status || status.healthy) return ''
  const reasons: string[] = []
  if (!status.pmaxPresent) reasons.push('兜底分区 pmax 不存在，分区结构需要人工修复')
  if (status.pmaxHasData) reasons.push('已经有数据写进兜底分区 pmax，说明此前的月分区缺失')
  if (status.missing.length) reasons.push(`缺少 ${status.missing.length} 个月份分区：${status.missing.join('、')}`)
  return reasons.join('；')
})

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

async function loadPartition() {
  try {
    partition.value = await getPartitionStatus()
  } catch {
    // 状态拿不到不影响查明细，保持上一次结果即可
  }
}

async function loadArchives() {
  try {
    archives.value = await getPlayLogArchives(20)
  } catch {
    // 归档台账拿不到不影响查明细，状态条少一行而已
  }
}

async function repair() {
  repairing.value = true
  try {
    const before = partition.value?.missing.length ?? 0
    partition.value = await repairPartitions()
    ElMessage.success(
      partition.value.healthy
        ? '分区已修复，pmax 为空'
        : `已执行修复，补齐 ${Math.max(before - partition.value.missing.length, 0)} 个分区`,
    )
  } catch {
    // 403/DDL 失败由请求层提示
  } finally {
    repairing.value = false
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
  void loadPartition()
  void loadArchives()
  void load()
})
</script>

<template>
  <div class="page page--fill">
    <div class="page-head">
      <div>
        <h2>播放明细</h2>
        <p class="muted">
          一行 = 一次播放会话（同一用户同一集 30 分钟内连续上报算一次）。日期范围必填，最长 92 天；导出最多 1 万行。
        </p>
      </div>
    </div>

    <p v-if="partition && partition.healthy" class="partition-ok">
      <span>分区正常 · {{ partition.existing.length }} 个 · 预建至 {{ builtUntil }} · 每天 04:20 自动维护</span>
      <span v-if="lastArchive" class="partition-archive">
        最近归档 {{ lastArchive.month }}（{{ formatCount(lastArchive.rowCount) }} 行）
      </span>
    </p>
    <el-alert
      v-else-if="partition"
      class="partition-bad"
      type="error"
      :closable="false"
      show-icon
      title="播放明细分区异常"
    >
      <template #default>
        <span>{{ partitionProblem }}</span>
        <el-button
          v-if="canRepair"
          class="repair-btn"
          size="small"
          type="danger"
          plain
          :loading="repairing"
          @click="repair"
        >
          立即修复
        </el-button>
        <span v-else class="repair-hint">请通知超管处理</span>
      </template>
    </el-alert>

    <el-alert
      v-if="archiveFailure"
      class="partition-bad"
      type="warning"
      :closable="false"
      show-icon
      title="过期分区归档失败，已暂停删除"
    >
      <span>
        {{ archiveFailure.partition }} 归档失败：{{ archiveFailure.failReason }}。分区已保留，
        每天 04:20 自动重试；修好对象存储后，超管可点「立即修复」重跑。
      </span>
    </el-alert>

    <div class="panel panel-fill">
      <div class="toolbar">
        <el-select
          v-model="filters.dramaId"
          placeholder="全部剧集"
          clearable
          filterable
          style="width: 180px"
        >
          <el-option v-for="item in dramas" :key="item.id" :label="item.title" :value="item.id" />
        </el-select>
        <el-input
          v-model.number="filters.uid"
          placeholder="用户 ID"
          clearable
          style="width: 120px"
          @keyup.enter="search"
        />
        <el-select v-model="filters.finished" placeholder="全部完播状态" clearable style="width: 132px">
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
          style="width: 230px"
        />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button @click="reset">重置</el-button>
        <el-button class="export-btn" :loading="exporting" @click="download">导出 CSV</el-button>
      </div>

      <div class="table-wrap" ref="wrap">
      <el-table :height="height" v-loading="loading" :data="rows" empty-text="该范围内没有播放记录">
        <el-table-column label="开始时间" min-width="142">
          <template #default="{ row }">
            <span class="started">{{ formatTime(row.startedAt) }}</span>
            <span v-if="row.lastAt !== row.startedAt" class="reported">上报 {{ formatTime(row.lastAt) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="剧名 / 集" min-width="168">
          <template #default="{ row }">
            <span class="dl">
              <span class="dl-title">{{ row.dramaTitle }}</span>
              <span class="ep">第 {{ row.episodeNo }} 集</span>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="用户" min-width="132">
          <template #default="{ row }">
            <span class="nowrap">{{ userCell(row) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="播放位置 / 时长" min-width="104" align="right">
          <template #default="{ row }">
            <span class="mono">{{ secLabel(row.maxPositionSec) }} / {{ secLabel(row.durationSec) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="完播" width="78" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.finished" size="small" type="success">完播</el-tag>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
      </el-table>
      </div>

      <el-pagination
        class="pager"
        layout="total, prev, pager, next, sizes"
        :total="total"
        v-model:current-page="page"
        v-model:page-size="size"
        :page-sizes="[10, 20, 50]"
        @current-change="load"
        @size-change="onSizeChange"
      />
    </div>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.toolbar .el-button + .el-button {
  margin-left: 0;
}

.dl {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

/* 剧名过长时截断，让「第 N 集」永远留在同一行：
   两行折行会让这一列比别处高，行高节奏就断了 */
.dl-title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ep {
  flex: 0 0 auto;
  color: var(--yc-ink-3);
  font-size: 12px;
}

/* 开始时间与「上报」合成一列：两列各占 140px 换来的信息量不值这个宽度，
   窄窗口下还会把「完播」挤到看不见 */
.started {
  display: block;
  white-space: nowrap;
}

.reported {
  display: block;
  margin-top: 1px;
  font-size: 11px;
  color: var(--yc-ink-3);
  white-space: nowrap;
}

.mono {
  font-variant-numeric: tabular-nums;
}

/* 「#9111（已注销）」这类只在 12px 下刚好一行，折行会变成「已注」+「销」 */
.nowrap {
  white-space: nowrap;
}

.partition-ok {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 14px;
  padding: 8px 12px;
  border: 1px solid var(--yc-border);
  border-radius: var(--yc-radius-sm);
  background: var(--yc-surface);
  color: var(--yc-ink-3);
  font-size: 12px;
}

.partition-archive {
  margin-left: auto;
  color: var(--yc-ink-3);
  white-space: nowrap;
}

.partition-ok::before {
  content: '';
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--yc-success);
}

.export-btn {
  margin-left: auto;
}

.partition-bad {
  margin-bottom: 12px;
}

.repair-btn {
  margin-left: 12px;
}

.repair-hint {
  margin-left: 12px;
  color: var(--yc-ink-3);
}
</style>