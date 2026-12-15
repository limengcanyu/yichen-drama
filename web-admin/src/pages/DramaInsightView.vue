<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchDramaFunnel, fetchDramaInsight } from '../api/admin'
import type { DramaInsightData, EpisodeInsight, FunnelData } from '../api/types'
import { axisLabels, chartPoints, niceMax, percent, smoothPath } from '../utils/dashboard'
import { barWidth, dropFromPrev, episodeBadge, funnelWidth } from '../utils/dramaInsight'
import { dramaStatus } from '../utils/status'
import { coverTone } from '../utils/cover'
import AppIcon from '../components/AppIcon.vue'
import { useXScrollFade } from '../composables/useXScrollFade'

const route = useRoute()
const router = useRouter()
const dramaId = Number(route.params.id)

// 分集明细 9 列，窄窗口必然横滑：给右缘一道渐隐，滚到底收掉
const {
  wrap: epWrap,
  canLeft: epCanLeft,
  canRight: epCanRight
} = useXScrollFade()

const days = ref(7)
const loading = ref(false)
const error = ref('')
const data = ref<DramaInsightData | null>(null)
const funnel = ref<FunnelData | null>(null)

const CHART_WIDTH = 600
const CHART_HEIGHT = 160

const METRICS = [
  { key: 'plays', label: '播放次数' },
  { key: 'users', label: '观看人数' },
  { key: 'finishes', label: '完播次数' },
  { key: 'unlocks', label: '解锁集数' },
] as const
type MetricKey = (typeof METRICS)[number]['key']
const metric = ref<MetricKey>('plays')

const series = computed(() => data.value?.series ?? [])
const summary = computed(() => data.value?.summary)
const episodes = computed<EpisodeInsight[]>(() => data.value?.episodes ?? [])

const labels = computed(() => axisLabels(series.value.map((p) => p.date), 7))
const values = computed(() => series.value.map((p) => p[metric.value]))
const max = computed(() => niceMax(values.value))
const path = computed(() => smoothPath(values.value, CHART_WIDTH, CHART_HEIGHT))
const area = computed(() =>
  path.value ? `${path.value} L ${CHART_WIDTH} ${CHART_HEIGHT} L 0 ${CHART_HEIGHT} Z` : '',
)

const hoverIndex = ref<number | null>(null)
const hover = computed(() => {
  const index = hoverIndex.value
  const point = index == null ? undefined : series.value[index]
  if (!point || index == null) return null
  const count = series.value.length
  const coords = chartPoints(values.value, CHART_WIDTH, CHART_HEIGHT)[index]
  return {
    point,
    value: point[metric.value],
    left: count <= 1 ? 50 : (index / (count - 1)) * 100,
    top: coords ? (coords.y / CHART_HEIGHT) * 100 : 0,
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
const isEmpty = computed(() => series.value.every((p) => p.plays === 0))
const metricLabel = computed(() => METRICS.find((m) => m.key === metric.value)?.label ?? '')

/** 到达率分母：第 1 集的去重人数 */
const headUsers = computed(() => episodes.value[0]?.users ?? 0)

function dropOf(index: number) {
  return dropFromPrev(episodes.value[index], episodes.value[index - 1])
}

/** 漏斗是附加面板：单独降级，取不到不影响上面的播放数据 */
async function loadFunnel() {
  try {
    funnel.value = await fetchDramaFunnel(dramaId, days.value)
  } catch {
    funnel.value = null
  }
}

async function load() {
  loading.value = true
  error.value = ''
  void loadFunnel()
  try {
    data.value = await fetchDramaInsight(dramaId, days.value)
  } catch {
    data.value = null
    error.value = '这部剧不存在或已删除'
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-loading="loading" class="page">
    <div class="topbar">
      <el-button link @click="router.push('/dramas')">‹ 剧集列表</el-button>
      <span class="spacer" />
      <el-radio-group v-if="!error" v-model="days" @change="load">
        <el-radio-button :value="7">近 7 天</el-radio-button>
        <el-radio-button :value="14">近 14 天</el-radio-button>
        <el-radio-button :value="30">近 30 天</el-radio-button>
      </el-radio-group>
      <el-button v-if="data" size="small" @click="router.push(`/dramas/${data.drama.id}`)">
        去编辑
      </el-button>
    </div>

    <el-empty v-if="error && !loading" :description="error">
      <el-button @click="router.push('/dramas')">返回列表</el-button>
    </el-empty>

    <template v-else-if="data">
      <div class="hero">
        <div class="cover" :class="`cover-tone-${coverTone(data.drama.title)}`">
          <img v-if="data.drama.coverUrl" :src="data.drama.coverUrl" alt="" />
          <span v-else>{{ data.drama.title.slice(0, 1) }}</span>
        </div>
        <div class="hero-main">
          <div class="hero-title">
            <h2>{{ data.drama.title }}</h2>
            <el-tag :type="dramaStatus(data.drama.status).type" size="small">
              {{ dramaStatus(data.drama.status).text }}
            </el-tag>
          </div>
          <p class="muted">
            共 {{ data.drama.totalEpisodes }} 集 · 免费 {{ data.drama.freeEpisodes }} 集。近
            {{ data.summary.days }} 天：{{ data.summary.users }} 人看过，{{ data.summary.plays }} 次播放。
          </p>
        </div>
      </div>

      <div class="cards stats">
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="users" :size="18" /></span>
          <div class="stat-body">
            <span class="stat-label">观看人数</span>
            <strong class="stat-value">{{ summary?.users ?? 0 }}</strong>
            <span class="stat-sub">按用户去重</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="play" :size="18" /></span>
          <div class="stat-body">
            <span class="stat-label">播放次数</span>
            <strong class="stat-value">{{ summary?.plays ?? 0 }}</strong>
            <span class="stat-sub">会话数，30 分钟合并</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="film" :size="18" /></span>
          <div class="stat-body">
            <span class="stat-label">播放集数</span>
            <strong class="stat-value">{{ summary?.episodes ?? 0 }}</strong>
            <span class="stat-sub">用户 × 集</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="gauge" :size="18" /></span>
          <div class="stat-body">
            <span class="stat-label">完播率</span>
            <strong class="stat-value">{{ percent(summary?.finishRate) }}</strong>
            <span class="stat-sub">{{ summary?.finishes ?? 0 }} 次完播</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="unlock" :size="18" /></span>
          <div class="stat-body">
            <span class="stat-label">解锁集数</span>
            <strong class="stat-value">{{ summary?.unlocks ?? 0 }}</strong>
            <span class="stat-sub">金币解锁</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="chart" :size="18" /></span>
          <div class="stat-body">
            <span class="stat-label">平均进度</span>
            <strong class="stat-value">{{ percent(summary?.avgProgress) }}</strong>
            <span class="stat-sub">位置 / 时长均值</span>
          </div>
        </div>
      </div>

      <div class="panel">
        <div class="panel-head">
          <h3>每日趋势</h3>
          <el-radio-group v-model="metric" size="small">
            <el-radio-button v-for="m in METRICS" :key="m.key" :value="m.key">
              {{ m.label }}
            </el-radio-button>
          </el-radio-group>
        </div>
        <div v-if="isEmpty && !loading" class="empty-chart">近 {{ days }} 天还没有播放记录</div>
        <template v-else>
          <div class="chart-wrap">
            <div class="y-axis">
              <span>{{ max }}</span>
              <span>{{ Math.round(max / 2) }}</span>
              <span>0</span>
            </div>
            <div class="chart-box" @mousemove="onMove" @mouseleave="hoverIndex = null">
              <svg
                class="chart"
                :viewBox="`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`"
                preserveAspectRatio="none"
                role="img"
                :aria-label="`${metricLabel}每日趋势`"
              >
                <defs>
                  <linearGradient id="insight-fill" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0" stop-color="var(--yc-primary)" stop-opacity="0.18" />
                    <stop offset="1" stop-color="var(--yc-primary)" stop-opacity="0" />
                  </linearGradient>
                </defs>
                <line :x1="0" :y1="CHART_HEIGHT" :x2="CHART_WIDTH" :y2="CHART_HEIGHT" class="axis" />
                <line
                  v-for="step in [0.25, 0.5, 0.75]"
                  :key="step"
                  :x1="0"
                  :y1="CHART_HEIGHT * step"
                  :x2="CHART_WIDTH"
                  :y2="CHART_HEIGHT * step"
                  class="grid"
                />
                <path v-if="area" :d="area" fill="url(#insight-fill)" />
                <path v-if="path" :d="path" class="line" />
                <template v-if="hover">
                  <line
                    :x1="(hover.left / 100) * CHART_WIDTH"
                    :y1="0"
                    :x2="(hover.left / 100) * CHART_WIDTH"
                    :y2="CHART_HEIGHT"
                    class="hover-line"
                  />
                  <circle
                    :cx="(hover.left / 100) * CHART_WIDTH"
                    :cy="(hover.top / 100) * CHART_HEIGHT"
                    r="3.5"
                    class="hover-dot"
                  />
                </template>
              </svg>
              <div
                v-if="hover"
                class="chart-tip"
                :class="{ 'tip-right': hover.left < 22 }"
                :style="{ left: `${hover.left}%`, top: `${hover.top}%` }"
              >
                <span class="tip-date">{{ hover.point.date }}</span>
                <span class="tip-value">{{ hover.value }} · {{ metricLabel }}</span>
              </div>
            </div>
          </div>
          <div class="x-axis">
            <span v-for="(label, index) in labels" :key="index">{{ label }}</span>
          </div>
          <div class="chart-foot">
            <span>峰值 {{ max }} · {{ metricLabel }}</span>
          </div>
        </template>
      </div>

      <div class="panel">
        <div class="panel-head">
          <h3>分集到达率</h3>
          <span class="muted">
            分母：近 {{ days }} 天看过第 1 集的 {{ headUsers }} 人（按人数，不按次数）
          </span>
        </div>
        <div v-if="headUsers === 0" class="empty-chart">还没有人看过第 1 集，无法计算到达率</div>
        <div v-else class="ep-list">
          <div v-for="(row, index) in episodes" :key="row.no" class="ep-row">
            <span class="ep-no">第 {{ row.no }} 集</span>
            <el-tag size="small" :type="episodeBadge(row).type" class="ep-badge">
              {{ episodeBadge(row).text }}
            </el-tag>
            <div class="ep-bar">
              <i :style="{ width: barWidth(row.reachRate) }" />
            </div>
            <span class="ep-rate">{{ percent(row.reachRate) }}</span>
            <span class="ep-users">{{ row.users }} 人</span>
            <span v-if="dropOf(index) !== null" class="ep-drop">↓ {{ percent(dropOf(index)) }}</span>
            <span v-else class="ep-drop placeholder" />
          </div>
        </div>
      </div>

      <div class="panel">
        <div class="panel-head">
          <h3>付费墙转化</h3>
          <span class="muted">
            严格口径：每一步只算前几步都做过的人；充值按区间内已支付订单计
          </span>
        </div>
        <el-alert
          v-if="funnel?.approximate"
          type="warning"
          :closable="false"
          show-icon
          class="funnel-alert"
          title="某一步用户超过 5 万，人数为下界"
        />
        <div v-if="!funnel || funnel.users === 0" class="empty-chart">
          近 {{ days }} 天还没有详情页曝光，无法计算漏斗
        </div>
        <div v-else class="funnel">
          <div v-for="(step, index) in funnel.steps" :key="step.key" class="funnel-row">
            <span class="funnel-label">{{ step.label }}</span>
            <div class="funnel-bar">
              <i :style="{ width: funnelWidth(step.users, funnel.users) }" />
            </div>
            <span class="funnel-users">{{ step.users }} 人</span>
            <span class="funnel-rate">{{ index === 0 ? '—' : percent(step.rate) }}</span>
            <span class="funnel-lost">
              {{ index === 0 || step.lost === 0 ? '' : `-${step.lost}` }}
            </span>
          </div>
        </div>
      </div>

      <div class="panel">
        <div class="panel-head">
          <h3>分集明细</h3>
          <span class="muted">完播率与平均进度按本集播放会话计算</span>
        </div>
        <div
          ref="epWrap"
          class="table-wrap xfade"
          :class="{ 'can-left': epCanLeft, 'can-right': epCanRight }"
        >
          <el-table :data="episodes" scrollbar-always-on>
            <el-table-column prop="no" label="集" width="56" />
            <el-table-column label="类型" width="92">
              <template #default="{ row }">
                <el-tag size="small" :type="episodeBadge(row).type">{{ episodeBadge(row).text }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="plays" label="播放次数" width="88" align="right" />
            <el-table-column prop="users" label="观看人数" width="88" align="right" />
            <el-table-column prop="finishes" label="完播" width="72" align="right" />
            <el-table-column label="完播率" width="84" align="right">
              <template #default="{ row }">{{ percent(row.finishRate) }}</template>
            </el-table-column>
            <el-table-column label="平均进度" width="92" align="right">
              <template #default="{ row }">{{ percent(row.avgProgress) }}</template>
            </el-table-column>
            <el-table-column prop="unlocks" label="解锁" width="64" align="right" />
            <el-table-column label="到达率" min-width="96" align="right">
              <template #default="{ row }">{{ percent(row.reachRate) }}</template>
            </el-table-column>
            <template #empty>
              <el-empty description="还没有分集" />
            </template>
          </el-table>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.funnel-alert {
  margin-bottom: 10px;
}

.funnel-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 5px 0;
}

.funnel-label {
  width: 92px;
  flex: none;
  font-size: 13px;
  color: var(--yc-ink-2);
}

.funnel-bar {
  flex: 1;
  height: 10px;
  background: var(--yc-track);
  border-radius: 5px;
  overflow: hidden;
}

.funnel-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(
    90deg,
    color-mix(in srgb, var(--yc-primary) 55%, #fff),
    var(--yc-primary)
  );
  border-radius: 5px;
  transition: width 0.25s ease;
}

.funnel-users {
  width: 68px;
  flex: none;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.funnel-rate {
  width: 56px;
  flex: none;
  font-size: 12px;
  color: var(--yc-ink-3);
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.funnel-lost {
  width: 52px;
  flex: none;
  font-size: 12px;
  color: var(--yc-danger);
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.topbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.stats {
  grid-template-columns: repeat(3, minmax(0, 1fr));
  margin-bottom: 16px;
}

@media (max-width: 1100px) {
  .stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.spacer {
  flex: 1;
}

.hero {
  display: flex;
  gap: 16px;
  padding: 16px 18px;
  background: var(--yc-surface);
  border: 1px solid var(--yc-border);
  border-radius: var(--yc-radius);
  box-shadow: var(--yc-shadow-sm);
}

.cover {
  width: 72px;
  height: 96px;
  border-radius: 6px;
  overflow: hidden;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  color: rgba(255, 255, 255, 0.86);
  font-size: 24px;
}

.cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.hero-main {
  min-width: 0;
}

.hero-title {
  display: flex;
  align-items: center;
  gap: 10px;
}

.hero-title h2 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.2px;
}

.hero .muted {
  margin: 6px 0 0;
}

.chart-wrap {
  display: flex;
  gap: 10px;
}

.y-axis {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  width: 48px;
  height: 160px;
  color: var(--yc-ink-3);
  font-size: 11px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.chart-box {
  position: relative;
  flex: 1;
  min-width: 0;
}

.chart {
  display: block;
  width: 100%;
  height: 160px;
  overflow: visible;
}

.axis {
  stroke: var(--yc-border);
  stroke-width: 1;
  vector-effect: non-scaling-stroke;
}

.grid {
  stroke: var(--yc-line);
  stroke-width: 1;
  stroke-dasharray: 4 4;
  vector-effect: non-scaling-stroke;
}

.line {
  fill: none;
  stroke: var(--yc-primary);
  stroke-width: 2;
  vector-effect: non-scaling-stroke;
  stroke-linejoin: round;
  stroke-linecap: round;
}

.hover-line {
  stroke: var(--yc-ink-3);
  stroke-width: 1;
  stroke-dasharray: 3 3;
  vector-effect: non-scaling-stroke;
  opacity: 0.55;
}

.hover-dot {
  fill: var(--yc-surface);
  stroke: var(--yc-primary);
  stroke-width: 2;
  vector-effect: non-scaling-stroke;
}

.chart-tip {
  position: absolute;
  z-index: 2;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 6px 9px;
  border-radius: 7px;
  background: var(--yc-side);
  color: var(--yc-surface);
  font-size: 11px;
  line-height: 1.5;
  white-space: nowrap;
  pointer-events: none;
  transform: translate(-50%, calc(-100% - 10px));
  box-shadow: 0 6px 16px rgba(17, 21, 30, 0.24);
}

.chart-tip.tip-right {
  transform: translate(8px, calc(-100% - 10px));
}

.tip-date {
  color: rgba(255, 255, 255, 0.6);
}

.x-axis {
  display: flex;
  justify-content: space-between;
  margin: 6px 0 0 58px;
  color: var(--yc-ink-3);
  font-size: 11px;
}

.chart-foot {
  margin: 6px 0 0 58px;
  color: var(--yc-ink-3);
  font-size: 11px;
}

.empty-chart {
  height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--yc-ink-3);
  font-size: 13px;
  background: repeating-linear-gradient(
    0deg,
    var(--yc-surface),
    var(--yc-surface) 39px,
    var(--yc-track) 40px
  );
  border-radius: 6px;
}

.ep-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 520px;
  overflow-y: auto;
  padding-right: 4px;
}

.ep-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.ep-no {
  width: 64px;
  flex: none;
  color: var(--yc-ink-2);
  font-variant-numeric: tabular-nums;
}

.ep-badge {
  flex: none;
  width: 76px;
  text-align: center;
}

.ep-bar {
  flex: 1;
  height: 8px;
  background: var(--yc-track);
  border-radius: 4px;
  overflow: hidden;
}

.ep-bar i {
  display: block;
  height: 100%;
  border-radius: 4px;
  background: linear-gradient(
    90deg,
    color-mix(in srgb, var(--yc-primary) 55%, #fff),
    var(--yc-primary)
  );
  transition: width 0.2s ease;
}

.ep-rate {
  width: 56px;
  flex: none;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.ep-users {
  width: 56px;
  flex: none;
  text-align: right;
  color: var(--yc-ink-3);
  font-variant-numeric: tabular-nums;
}

.ep-drop {
  width: 64px;
  flex: none;
  text-align: right;
  color: var(--yc-danger);
  font-variant-numeric: tabular-nums;
}

.ep-drop.placeholder {
  visibility: hidden;
}
</style>