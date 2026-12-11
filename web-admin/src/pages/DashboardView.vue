<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchDashboard } from '../api/admin'
import type { DailyPoint, DashboardData } from '../api/types'
import { axisLabels, kpiMoney, linePoints, niceMax, percent } from '../utils/dashboard'

const days = ref(7)
const loading = ref(false)
const data = ref<DashboardData | null>(null)

const CHART_WIDTH = 600
const CHART_HEIGHT = 160

const series = computed<DailyPoint[]>(() => data.value?.series ?? [])
const summary = computed(() => data.value?.summary)
const labels = computed(() => axisLabels(series.value.map((p) => p.date), 7))
const isEmpty = computed(() =>
  series.value.every((p) => p.revenueCents === 0 && p.plays === 0 && p.unlocks === 0 && p.newUsers === 0),
)

const revenueValues = computed(() => series.value.map((p) => p.revenueCents))
const playValues = computed(() => series.value.map((p) => p.plays))
const revenueMax = computed(() => niceMax(revenueValues.value))
const playMax = computed(() => niceMax(playValues.value))

const revenueLine = computed(() => linePoints(revenueValues.value, CHART_WIDTH, CHART_HEIGHT))
const playLine = computed(() => linePoints(playValues.value, CHART_WIDTH, CHART_HEIGHT))
const revenueArea = computed(() =>
  revenueLine.value ? `0,${CHART_HEIGHT} ${revenueLine.value} ${CHART_WIDTH},${CHART_HEIGHT}` : '',
)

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
  <div v-loading="loading" class="page">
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

    <div class="cards">
      <div class="card">
        <span class="card-label">今日充值</span>
        <strong class="card-value">{{ kpiMoney(summary?.revenueCents) }}</strong>
        <span class="card-sub">{{ summary?.paidOrders ?? 0 }} 笔已支付</span>
      </div>
      <div class="card">
        <span class="card-label">今日解锁</span>
        <strong class="card-value">{{ summary?.unlocks ?? 0 }}</strong>
        <span class="card-sub">集</span>
      </div>
      <div class="card">
        <span class="card-label">今日新增用户</span>
        <strong class="card-value">{{ summary?.newUsers ?? 0 }}</strong>
        <span class="card-sub">人</span>
      </div>
      <div class="card">
        <span class="card-label">今日播放集数</span>
        <strong class="card-value">{{ summary?.episodes ?? 0 }}</strong>
        <span class="card-sub">{{ summary?.plays ?? 0 }} 次播放 · 完播 {{ summary?.finishes ?? 0 }} 次</span>
      </div>
      <div class="card">
        <span class="card-label">今日完播率</span>
        <strong class="card-value">{{ percent(summary?.finishRate) }}</strong>
        <span class="card-sub">{{ summary?.finishes ?? 0 }} / {{ summary?.plays ?? 0 }}</span>
      </div>
      <div class="card">
        <span class="card-label">近 {{ days }} 天充值</span>
        <strong class="card-value">
          {{ kpiMoney(series.reduce((sum, p) => sum + p.revenueCents, 0)) }}
        </strong>
        <span class="card-sub">区间合计</span>
      </div>
    </div>

    <div class="panel">
      <div class="panel-head">
        <h3>趋势</h3>
        <div class="legend">
          <span class="dot revenue" />充值金额
          <span class="dot plays" />播放次数
        </div>
      </div>
      <div v-if="isEmpty && !loading" class="empty-chart">区间内还没有数据</div>
      <div v-else class="chart-wrap">
        <div class="y-axis">
          <span>{{ revenueMax > 0 ? kpiMoney(revenueMax) : '' }}</span>
          <span>¥0</span>
        </div>
        <svg
          class="chart"
          :viewBox="`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`"
          preserveAspectRatio="none"
          role="img"
          aria-label="充值金额与播放次数趋势"
        >
          <line :x1="0" :y1="CHART_HEIGHT" :x2="CHART_WIDTH" :y2="CHART_HEIGHT" class="axis" />
          <line :x1="0" :y1="0" :x2="CHART_WIDTH" :y2="0" class="grid" />
          <line :x1="0" :y1="CHART_HEIGHT / 2" :x2="CHART_WIDTH" :y2="CHART_HEIGHT / 2" class="grid" />
          <polygon v-if="revenueArea" :points="revenueArea" class="area" />
          <polyline :points="revenueLine" class="line revenue" />
          <polyline :points="playLine" class="line plays" />
        </svg>
      </div>
      <div class="x-axis">
        <span v-for="(label, index) in labels" :key="index">{{ label }}</span>
      </div>
      <div class="chart-foot">
        <span>金额峰值 {{ kpiMoney(revenueMax) }}</span>
        <span>播放峰值 {{ playMax }} 次</span>
      </div>
    </div>

    <div class="panel">
      <div class="panel-head">
        <h3>热剧榜 · 近 {{ days }} 天</h3>
        <span class="muted">按播放次数排序</span>
      </div>
      <el-table v-if="data?.topDramas.length" :data="data.topDramas" border stripe>
        <el-table-column type="index" label="#" width="60" />
        <el-table-column prop="title" label="剧名" min-width="150" show-overflow-tooltip />
        <el-table-column label="播放次数" width="96" align="right">
          <template #default="{ row }">{{ row.plays }}</template>
        </el-table-column>
        <el-table-column label="播放集数" width="96" align="right">
          <template #default="{ row }">{{ row.episodes }}</template>
        </el-table-column>
        <el-table-column label="完播次数" width="96" align="right">
          <template #default="{ row }">{{ row.finishes }}</template>
        </el-table-column>
        <el-table-column label="解锁集数" width="96" align="right">
          <template #default="{ row }">{{ row.unlocks }}</template>
        </el-table-column>
      </el-table>
      <el-empty v-else description="区间内还没有播放数据" />
    </div>
  </div>
</template>

<style scoped>
.page {
  padding: 20px 24px;
}

.page-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.range {
  flex: none;
  white-space: nowrap;
}

.page-head h2 {
  margin: 0 0 4px;
  font-size: 20px;
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
  gap: 12px;
  margin: 16px 0;
}

.card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 14px 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}

.card-label {
  color: #8a8f99;
  font-size: 13px;
}

.card-value {
  font-size: 24px;
  font-variant-numeric: tabular-nums;
  line-height: 1.2;
}

.card-sub {
  color: #a8adb8;
  font-size: 12px;
}

.panel {
  padding: 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  margin-bottom: 16px;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.panel-head h3 {
  margin: 0;
  font-size: 15px;
}

.legend {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #8a8f99;
  font-size: 12px;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

.dot.revenue {
  background: #4e7df2;
}

.dot.plays {
  background: #12a150;
  margin-left: 8px;
}

.chart-wrap {
  display: flex;
  gap: 8px;
}

.y-axis {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  width: 72px;
  height: 160px;
  color: #a8adb8;
  font-size: 11px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.chart {
  flex: 1;
  height: 160px;
}

.axis {
  stroke: #dfe3ea;
  stroke-width: 1;
}

.grid {
  stroke: #f0f2f6;
  stroke-width: 1;
  stroke-dasharray: 4 4;
}

.line {
  fill: none;
  stroke-width: 2;
  vector-effect: non-scaling-stroke;
  stroke-linejoin: round;
}

.line.revenue {
  stroke: #4e7df2;
}

.line.plays {
  stroke: #12a150;
}

.area {
  fill: rgba(78, 125, 242, 0.08);
}

.x-axis {
  display: flex;
  justify-content: space-between;
  margin: 6px 0 0 80px;
  color: #a8adb8;
  font-size: 11px;
}

.chart-foot {
  display: flex;
  gap: 18px;
  margin: 6px 0 0 80px;
  color: #a8adb8;
  font-size: 11px;
}

.empty-chart {
  height: 160px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #a8adb8;
  font-size: 13px;
  background: repeating-linear-gradient(0deg, #fff, #fff 39px, #f4f6fa 40px);
  border-radius: 6px;
}
</style>