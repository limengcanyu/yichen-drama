<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchDashboard } from '../api/admin'
import type { DailyPoint, DashboardData } from '../api/types'
import { kpiMoney, percent } from '../utils/dashboard'
import KpiCard from '../components/KpiCard.vue'
import TrendChart from '../components/TrendChart.vue'
import type { TrendSeries } from '../components/trend'
import { useTableFill } from '../composables/useTableFill'

const days = ref(7)
const loading = ref(false)
const data = ref<DashboardData | null>(null)

/** 榜单面板占剩余高度的一部分，表格拿到像素高度才会切成「表头固定 + 行内滚」 */
const { wrap: rankWrap, height: rankHeight } = useTableFill()

const series = computed<DailyPoint[]>(() => data.value?.series ?? [])
const summary = computed(() => data.value?.summary)

const dates = computed(() => series.value.map((p) => p.date))
const chartSeries = computed<TrendSeries[]>(() => [
  {
    key: 'revenue',
    label: '充值',
    color: 'var(--yc-primary)',
    values: series.value.map((p) => p.revenueCents),
    format: (v) => kpiMoney(v),
    area: true,
  },
  {
    key: 'plays',
    label: '播放',
    color: 'var(--yc-success)',
    values: series.value.map((p) => p.plays),
    format: (v) => `${v} 次`,
  },
])

const revenueTotal = computed(() => series.value.reduce((sum, p) => sum + p.revenueCents, 0))

async function load() {
  loading.value = true
  try {
    data.value = await fetchDashboard(days.value)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-loading="loading" class="page page--fill page--dashboard">
    <div class="page-head">
      <div>
        <h2>数据看板</h2>
        <p class="muted">播放次数按播放会话计（同一用户同一集 30 分钟内只算一次），播放集数按「用户 × 集」去重。</p>
      </div>
      <el-radio-group v-model="days" class="range" @change="load">
        <el-radio-button :value="7">近 7 天</el-radio-button>
        <el-radio-button :value="14">近 14 天</el-radio-button>
        <el-radio-button :value="30">近 30 天</el-radio-button>
      </el-radio-group>
    </div>

    <div class="cards stats">
      <KpiCard
        icon="wallet"
        label="今日充值"
        :value="kpiMoney(summary?.revenueCents)"
        :sub="`${summary?.paidOrders ?? 0} 笔已支付`"
      />
      <KpiCard
        icon="unlock"
        tone="warning"
        label="今日解锁"
        :value="summary?.unlocks ?? 0"
        unit="集"
        sub="付费解锁的分集"
      />
      <KpiCard
        icon="user-plus"
        tone="success"
        label="今日新增用户"
        :value="summary?.newUsers ?? 0"
        unit="人"
        sub="注册即计入"
      />
      <KpiCard
        icon="play"
        label="今日播放集数"
        :value="summary?.episodes ?? 0"
        unit="集"
        :sub="`${summary?.plays ?? 0} 次播放 · 完播 ${summary?.finishes ?? 0} 次`"
      />
      <KpiCard
        icon="gauge"
        tone="success"
        label="今日完播率"
        :value="percent(summary?.finishRate)"
        :sub="`${summary?.finishes ?? 0} / ${summary?.plays ?? 0} 次播放`"
      />
      <KpiCard
        icon="chart"
        :label="`近 ${days} 天充值`"
        :value="kpiMoney(revenueTotal)"
        sub="区间合计"
      />
    </div>

    <div class="panel panel-chart">
      <div class="panel-head">
        <div>
          <h3>趋势</h3>
          <p class="muted">充值金额看左轴（元），播放次数看右轴（次）</p>
        </div>
        <div class="legend">
          <span class="swatch revenue" />充值金额
          <span class="swatch plays" />播放次数
        </div>
      </div>

      <TrendChart
        :dates="dates"
        :series="chartSeries"
        :axis-width="72"
        :left-format="(v) => kpiMoney(v)"
        :right-format="(v) => `${v} 次`"
        tip-variant="card"
        empty-text="区间内还没有数据"
        aria-label="充值金额与播放次数趋势"
      >
        <template #tip="{ index }">
          <span class="tip-date">{{ dates[index] }}</span>
          <span class="tip-row"><i class="swatch revenue" />充值 {{ kpiMoney(series[index]?.revenueCents ?? 0) }}</span>
          <span class="tip-row"><i class="swatch plays" />播放 {{ series[index]?.plays ?? 0 }} 次</span>
          <span class="tip-row"><i class="swatch unlock" />解锁 {{ series[index]?.unlocks ?? 0 }} 集</span>
        </template>
      </TrendChart>
    </div>

    <div class="panel panel-rank">
      <div class="panel-head">
        <div>
          <h3>热剧榜</h3>
          <p class="muted">近 {{ days }} 天按播放次数排序</p>
        </div>
      </div>
      <div ref="rankWrap" class="table-wrap">
        <el-table
          :data="data?.topDramas ?? []"
          :height="rankHeight"
          class="rank-table"
          empty-text="区间内还没有播放数据"
        >
          <el-table-column label="#" width="56">
            <template #default="{ $index }">
              <span class="rank" :class="{ top: $index < 3 }">{{ $index + 1 }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="title" label="剧名" min-width="160" show-overflow-tooltip />
          <el-table-column label="播放次数" width="100" align="right">
            <template #default="{ row }">{{ row.plays }}</template>
          </el-table-column>
          <el-table-column label="播放集数" width="100" align="right">
            <template #default="{ row }">{{ row.episodes }}</template>
          </el-table-column>
          <el-table-column label="完播次数" width="100" align="right">
            <template #default="{ row }">{{ row.finishes }}</template>
          </el-table-column>
          <el-table-column label="解锁集数" width="100" align="right">
            <template #default="{ row }">{{ row.unlocks }}</template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </div>
</template>

<style scoped>
.range {
  flex: none;
  white-space: nowrap;
}

/* 六张统计卡按三列排，两行对齐 */
.stats {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

/* 900 以下就塌成两列会让六张卡变成三行、多占 150px 高，锁高页面直接被挤到溢出；
   820 宽三列每张 256 仍放得下，所以断点压到 760 */
@media (max-width: 760px) {
  .stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}


.legend {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--yc-ink-3);
  font-size: 12px;
}

.swatch {
  display: inline-block;
  width: 8px;
  height: 8px;
  flex: none;
  border-radius: 2px;
}

.swatch.revenue {
  background: var(--yc-primary);
}

.swatch.plays {
  margin-left: 8px;
  background: var(--yc-success);
}

.swatch.unlock {
  background: var(--yc-warning);
}

/* tooltip 走 TrendChart 的 #tip 插槽，插槽内容属于本页作用域，样式得写在这里 */
.tip-date {
  font-size: 11px;
  color: var(--yc-ink-3);
  font-variant-numeric: tabular-nums;
}

.tip-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--yc-ink-2);
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

.tip-row .swatch.plays {
  margin-left: 0;
}

.rank {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--yc-ink-3);
  background: var(--yc-surface-2);
  font-variant-numeric: tabular-nums;
}

.rank.top {
  color: var(--yc-primary);
  background: var(--yc-primary-weak);
}
</style>