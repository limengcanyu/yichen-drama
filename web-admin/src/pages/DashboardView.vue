<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { fetchDashboard } from '../api/admin'
import type { DailyPoint, DashboardData } from '../api/types'
import { axisLabels, chartPoints, kpiMoney, niceMax, percent, smoothPath } from '../utils/dashboard'
import AppIcon from '../components/AppIcon.vue'
import { useTableFill } from '../composables/useTableFill'

const days = ref(7)
const loading = ref(false)
const data = ref<DashboardData | null>(null)

/** 榜单面板占剩余高度的一部分，表格拿到像素高度才会切成「表头固定 + 行内滚」 */
const { wrap: rankWrap, height: rankHeight } = useTableFill()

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
const revenueTotal = computed(() => series.value.reduce((sum, p) => sum + p.revenueCents, 0))
const revenueMax = computed(() => niceMax(revenueValues.value))
const playMax = computed(() => niceMax(playValues.value))

const revenuePath = computed(() => smoothPath(revenueValues.value, CHART_WIDTH, CHART_HEIGHT))
const playPath = computed(() => smoothPath(playValues.value, CHART_WIDTH, CHART_HEIGHT))
const revenueArea = computed(() =>
  revenuePath.value
    ? `${revenuePath.value} L ${CHART_WIDTH} ${CHART_HEIGHT} L 0 ${CHART_HEIGHT} Z`
    : '',
)

const hoverIndex = ref<number | null>(null)

/** 悬停读数：竖线位置、两条线的落点、当天四项数字，一次算好给模板用。 */
const hover = computed(() => {
  const index = hoverIndex.value
  const point = index == null ? undefined : series.value[index]
  if (!point || index == null) return null
  const count = series.value.length
  const revenue = chartPoints(revenueValues.value, CHART_WIDTH, CHART_HEIGHT)[index]
  const plays = chartPoints(playValues.value, CHART_WIDTH, CHART_HEIGHT)[index]
  return {
    point,
    left: count <= 1 ? 50 : (index / (count - 1)) * 100,
    revenueTop: revenue ? (revenue.y / CHART_HEIGHT) * 100 : 0,
    playTop: plays ? (plays.y / CHART_HEIGHT) * 100 : 0,
  }
})

function onMove(event: MouseEvent) {
  const count = series.value.length
  if (!count) return
  const rect = (event.currentTarget as HTMLElement).getBoundingClientRect()
  if (!rect.width) return
  const ratio = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width))
  hoverIndex.value = Math.round(ratio * (count - 1))
}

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
      <div class="card stat">
        <span class="stat-icon"><AppIcon name="wallet" :size="17" /></span>
        <div class="stat-body">
          <span class="stat-label">今日充值</span>
          <strong class="stat-value">{{ kpiMoney(summary?.revenueCents) }}</strong>
          <span class="stat-sub">{{ summary?.paidOrders ?? 0 }} 笔已支付</span>
        </div>
      </div>
      <div class="card stat">
        <span class="stat-icon tone-warning"><AppIcon name="unlock" :size="17" /></span>
        <div class="stat-body">
          <span class="stat-label">今日解锁</span>
          <strong class="stat-value">{{ summary?.unlocks ?? 0 }}<small>集</small></strong>
          <span class="stat-sub">付费解锁的分集</span>
        </div>
      </div>
      <div class="card stat">
        <span class="stat-icon tone-success"><AppIcon name="user-plus" :size="17" /></span>
        <div class="stat-body">
          <span class="stat-label">今日新增用户</span>
          <strong class="stat-value">{{ summary?.newUsers ?? 0 }}<small>人</small></strong>
          <span class="stat-sub">注册即计入</span>
        </div>
      </div>
      <div class="card stat">
        <span class="stat-icon"><AppIcon name="play" :size="17" /></span>
        <div class="stat-body">
          <span class="stat-label">今日播放集数</span>
          <strong class="stat-value">{{ summary?.episodes ?? 0 }}<small>集</small></strong>
          <span class="stat-sub">{{ summary?.plays ?? 0 }} 次播放 · 完播 {{ summary?.finishes ?? 0 }} 次</span>
        </div>
      </div>
      <div class="card stat">
        <span class="stat-icon tone-success"><AppIcon name="gauge" :size="17" /></span>
        <div class="stat-body">
          <span class="stat-label">今日完播率</span>
          <strong class="stat-value">{{ percent(summary?.finishRate) }}</strong>
          <span class="stat-sub">{{ summary?.finishes ?? 0 }} / {{ summary?.plays ?? 0 }} 次播放</span>
        </div>
      </div>
      <div class="card stat">
        <span class="stat-icon"><AppIcon name="chart" :size="17" /></span>
        <div class="stat-body">
          <span class="stat-label">近 {{ days }} 天充值</span>
          <strong class="stat-value">{{ kpiMoney(revenueTotal) }}</strong>
          <span class="stat-sub">区间合计</span>
        </div>
      </div>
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

      <div v-if="isEmpty && !loading" class="empty-chart">区间内还没有数据</div>
      <template v-else>
        <div class="plot-wrap">
          <div class="axis">
            <span style="top: 0">{{ kpiMoney(revenueMax) }}</span>
            <span style="top: 50%">{{ kpiMoney(Math.round(revenueMax / 2)) }}</span>
            <span style="top: 100%">¥0</span>
          </div>

          <div class="plot" @mousemove="onMove" @mouseleave="hoverIndex = null">
            <svg
              class="chart"
              :viewBox="`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`"
              preserveAspectRatio="none"
              role="img"
              aria-label="充值金额与播放次数趋势"
            >
              <defs>
                <linearGradient id="ycRevFill" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#3f5fe0" stop-opacity="0.2" />
                  <stop offset="100%" stop-color="#3f5fe0" stop-opacity="0" />
                </linearGradient>
              </defs>
              <line v-for="i in 4" :key="i" x1="0" :y1="((i - 1) * CHART_HEIGHT) / 3" :x2="CHART_WIDTH" :y2="((i - 1) * CHART_HEIGHT) / 3" class="grid" />
              <path v-if="revenueArea" :d="revenueArea" fill="url(#ycRevFill)" />
              <path :d="revenuePath" class="line revenue" />
              <path :d="playPath" class="line plays" />
            </svg>

            <template v-if="hover">
              <span class="hover-line" :style="{ left: `${hover.left}%` }" />
              <span class="hover-dot revenue" :style="{ left: `${hover.left}%`, top: `${hover.revenueTop}%` }" />
              <span class="hover-dot plays" :style="{ left: `${hover.left}%`, top: `${hover.playTop}%` }" />
              <div class="tip" :class="{ flip: hover.left > 68 }" :style="{ left: `${hover.left}%` }">
                <span class="tip-date">{{ hover.point.date }}</span>
                <span class="tip-row"><i class="swatch revenue" />充值 {{ kpiMoney(hover.point.revenueCents) }}</span>
                <span class="tip-row"><i class="swatch plays" />播放 {{ hover.point.plays }} 次</span>
                <span class="tip-row"><i class="swatch unlock" />解锁 {{ hover.point.unlocks }} 集</span>
              </div>
            </template>
          </div>

          <div class="axis axis-right">
            <span style="top: 0">{{ playMax }} 次</span>
            <span style="top: 50%">{{ Math.round(playMax / 2) }}</span>
            <span style="top: 100%">0</span>
          </div>
        </div>

        <div class="x-axis">
          <span v-for="(label, index) in labels" :key="index">{{ label }}</span>
        </div>
      </template>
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

.plot-wrap {
  display: flex;
  gap: 10px;
  padding-top: 6px;
}

.axis {
  position: relative;
  width: 72px;
  /* 图高跟着视口走：大屏不把曲线拉长，小屏也保住两条刻度线之间的可读距离 */
  height: clamp(150px, 18vh, 230px);
  flex: none;
  color: var(--yc-ink-3);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

.axis span {
  position: absolute;
  right: 0;
  transform: translateY(-50%);
  white-space: nowrap;
}

.axis-right {
  width: 40px;
}

.axis-right span {
  left: 0;
  right: auto;
}

.plot {
  position: relative;
  flex: 1;
  height: clamp(150px, 18vh, 230px);
  cursor: crosshair;
}

.chart {
  display: block;
  width: 100%;
  height: 100%;
}

.grid {
  stroke: var(--yc-border);
  stroke-width: 1;
  stroke-dasharray: 3 5;
  vector-effect: non-scaling-stroke;
}

.line {
  fill: none;
  stroke-width: 2;
  vector-effect: non-scaling-stroke;
  stroke-linecap: round;
  stroke-linejoin: round;
}

.line.revenue {
  stroke: var(--yc-primary);
}

.line.plays {
  stroke: var(--yc-success);
}

.hover-line {
  position: absolute;
  top: 0;
  bottom: 0;
  width: 1px;
  background: var(--yc-border-strong);
  transform: translateX(-0.5px);
  pointer-events: none;
}

.hover-dot {
  position: absolute;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  border: 2px solid #fff;
  transform: translate(-50%, -50%);
  pointer-events: none;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.25);
}

.hover-dot.revenue {
  background: var(--yc-primary);
}

.hover-dot.plays {
  background: var(--yc-success);
}

.tip {
  position: absolute;
  top: 2px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 132px;
  padding: 8px 10px;
  border: 1px solid var(--yc-border);
  border-radius: 8px;
  background: var(--yc-surface);
  box-shadow: var(--yc-shadow);
  transform: translateX(10px);
  pointer-events: none;
  z-index: 2;
}

.tip.flip {
  transform: translateX(calc(-100% - 10px));
}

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

.x-axis {
  display: flex;
  margin: 8px 40px 0 82px;
  color: var(--yc-ink-3);
  font-size: 11px;
}

.x-axis span {
  flex: 1;
  text-align: center;
}

.x-axis span:first-child {
  text-align: left;
}

.x-axis span:last-child {
  text-align: right;
}

.empty-chart {
  display: flex;
  align-items: center;
  justify-content: center;
  height: clamp(150px, 18vh, 230px);
  color: var(--yc-ink-3);
  font-size: 13px;
  background: repeating-linear-gradient(0deg, var(--yc-surface), var(--yc-surface) 39px, var(--yc-surface-2) 40px);
  border-radius: var(--yc-radius-sm);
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