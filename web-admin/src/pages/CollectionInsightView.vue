<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchCollectionInsight } from '../api/admin'
import type { CollectionInsightData } from '../api/types'
import { axisLabels, chartPoints, niceMax, percent, smoothPath } from '../utils/dashboard'
import { funnelSteps, funnelWidth, hasNoEvents, memberWidth } from '../utils/collectionInsight'
import { collectionStatus } from '../utils/status'
import AppIcon from '../components/AppIcon.vue'
import { useXScrollFade } from '../composables/useXScrollFade'

const route = useRoute()
const router = useRouter()
const collectionId = Number(route.params.id)

// 成员表 6 列，窄窗口放不下时给右缘一道渐隐（放得下就完全不显示）
const {
  wrap: memberWrap,
  canLeft: memberCanLeft,
  canRight: memberCanRight
} = useXScrollFade()

const days = ref(7)
const loading = ref(false)
const error = ref('')
const data = ref<CollectionInsightData | null>(null)

const CHART_WIDTH = 600
const CHART_HEIGHT = 160

const METRICS = [
  { key: 'shows', label: '曝光' },
  { key: 'views', label: '进入' },
  { key: 'clicks', label: '点剧' },
] as const
type MetricKey = (typeof METRICS)[number]['key']
const metric = ref<MetricKey>('views')

const summary = computed(() => data.value?.summary)
const daily = computed(() => data.value?.daily ?? [])
const members = computed(() => data.value?.members ?? [])

const values = computed(() => daily.value.map((p) => p[metric.value]))
// 三个指标都是「次数」，2.5 这种半点刻度没人读得懂：上限取偶数，刻度就是整数
const max = computed(() => {
  const raw = niceMax(values.value)
  return raw % 2 === 0 ? raw : raw + 1
})
const labels = computed(() => axisLabels(daily.value.map((p) => p.date), 7))
const path = computed(() => smoothPath(values.value, CHART_WIDTH, CHART_HEIGHT))
const area = computed(() =>
  path.value ? `${path.value} L ${CHART_WIDTH} ${CHART_HEIGHT} L 0 ${CHART_HEIGHT} Z` : '',
)

const hoverIndex = ref<number | null>(null)
const hover = computed(() => {
  const index = hoverIndex.value
  const point = index == null ? undefined : daily.value[index]
  if (!point || index == null) return null
  const count = daily.value.length
  const coords = chartPoints(values.value, CHART_WIDTH, CHART_HEIGHT)[index]
  return {
    point,
    value: point[metric.value],
    left: count <= 1 ? 50 : (index / (count - 1)) * 100,
    top: coords ? (coords.y / CHART_HEIGHT) * 100 : 0,
  }
})

function onMove(event: MouseEvent) {
  const count = daily.value.length
  if (!count) return
  const rect = (event.currentTarget as HTMLElement).getBoundingClientRect()
  if (!rect.width) return
  const ratio = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width))
  hoverIndex.value = Math.round(ratio * (count - 1))
}

const steps = computed(() => (summary.value ? funnelSteps(summary.value) : []))
// 分母取四段里最大的那一段，不是第一段：曝光为 0、进入为 1 时，按第一段算会让四根条全空
const stepBase = computed(() => Math.max(0, ...steps.value.map((step) => step.value)))
const noEvents = computed(() => (summary.value ? hasNoEvents(summary.value) : false))
const maxClicks = computed(() => Math.max(0, ...members.value.map((m) => m.clicks)))
const metricLabel = computed(() => METRICS.find((m) => m.key === metric.value)?.label ?? '')

/** 峰值只有 1～2 时，一半是小数；四舍五入会打出「1 / 1 / 0」三个刻度，看着像坏了。 */
function tickOf(value: number): string {
  return Number.isInteger(value) ? String(value) : value.toFixed(1)
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    data.value = await fetchCollectionInsight(collectionId, days.value)
  } catch {
    data.value = null
    error.value = '这个专题不存在或已被删除'
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div v-loading="loading" class="page">
    <div class="topbar">
      <el-button link @click="router.push('/collections')">‹ 专题列表</el-button>
      <span class="spacer" />
      <el-radio-group v-if="!error" v-model="days" @change="load">
        <el-radio-button :value="7">近 7 天</el-radio-button>
        <el-radio-button :value="14">近 14 天</el-radio-button>
        <el-radio-button :value="30">近 30 天</el-radio-button>
      </el-radio-group>
      <el-button v-if="data" size="small" @click="router.push(`/collections/${collectionId}`)">
        去编排
      </el-button>
    </div>

    <el-empty v-if="error && !loading" :description="error">
      <el-button @click="router.push('/collections')">返回列表</el-button>
    </el-empty>

    <template v-else-if="data">
      <div class="hero">
        <div class="badge">
          <AppIcon name="layers" :size="20" />
        </div>
        <div class="hero-main">
          <div class="hero-title">
            <h2>{{ data.name }}</h2>
            <el-tag :type="collectionStatus(data.status).type" size="small">
              {{ collectionStatus(data.status).text }}
            </el-tag>
          </div>
          <p class="muted">
            {{ data.members.length }} 部成员剧 · 近 {{ data.days }} 天：{{ data.summary.views }} 次进入、{{
              data.summary.clicks
            }}
            次点剧。次数含未登录访问，人数只算登录用户。
          </p>
        </div>
      </div>

      <el-alert
        v-if="data.status === 0"
        type="info"
        :closable="false"
        show-icon
        class="draft-hint"
        title="草稿专题观众端看不到，数据通常是全 0；上架后再回来看"
      />

      <div class="panel">
        <div class="panel-head">
          <h3>曝光到播放</h3>
          <span class="muted">最后一段是「点过并看过」的人数，不是这些剧的全部播放人数</span>
        </div>
        <div v-if="noEvents" class="empty-chart">
          近 {{ data.days }} 天还没有专题埋点，H5 接入后才有数
        </div>
        <template v-else>
          <div class="funnel">
            <div v-for="step in steps" :key="step.key" class="funnel-row">
              <span class="funnel-label">{{ step.label }}</span>
              <div class="funnel-bar">
                <i :style="{ width: funnelWidth(step.value, stepBase) }" />
              </div>
              <span class="funnel-value">{{ step.value }} {{ step.unit }}</span>
              <span class="funnel-users">{{ step.users }} 人</span>
            </div>
          </div>
          <div class="rates">
            <div class="rate">
              <span class="rate-label">曝光 → 进入</span>
              <strong>{{ percent(summary?.showToView) }}</strong>
            </div>
            <div class="rate">
              <span class="rate-label">进入 → 点剧</span>
              <strong>{{ percent(summary?.viewToClick) }}</strong>
            </div>
            <div class="rate">
              <span class="rate-label">点剧 → 看过</span>
              <strong>{{ percent(summary?.clickToPlay) }}</strong>
            </div>
          </div>
        </template>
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
        <div v-if="noEvents" class="empty-chart">还没有数据</div>
        <template v-else>
          <div class="chart-wrap">
            <div class="y-axis">
              <span>{{ tickOf(max) }}</span>
              <span>{{ tickOf(max / 2) }}</span>
              <span>0</span>
            </div>
            <div class="chart-box" @mousemove="onMove" @mouseleave="hoverIndex = null">
              <svg
                class="chart"
                :viewBox="`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`"
                preserveAspectRatio="none"
                role="img"
                :aria-label="`专题${metricLabel}每日趋势`"
              >
                <defs>
                  <linearGradient id="collection-fill" x1="0" y1="0" x2="0" y2="1">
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
                <path v-if="area" :d="area" fill="url(#collection-fill)" />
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
        </template>
      </div>

      <div class="panel">
        <div class="panel-head">
          <h3>成员表现</h3>
          <span class="muted">「点过也看过」按同一部剧算交集；没被点过的剧这一列是 0</span>
        </div>
        <div
          ref="memberWrap"
          class="table-wrap xfade"
          :class="{ 'can-left': memberCanLeft, 'can-right': memberCanRight }"
        >
          <el-table :data="members" scrollbar-always-on>
            <el-table-column label="剧" min-width="160">
              <template #default="{ row }">
                <router-link :to="`/dramas/${row.dramaId}/insight`" class="drama-link">
                  {{ row.title }}
                </router-link>
              </template>
            </el-table-column>
            <el-table-column prop="clicks" label="点剧次数" width="76" align="right" />
            <el-table-column prop="clickUsers" label="点剧人数" width="76" align="right" />
            <el-table-column label="点击占比" min-width="104">
              <template #default="{ row }">
                <div class="member-bar">
                  <i :style="{ width: memberWidth(row.clicks, maxClicks) }" />
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="playedUsers" label="点过也看过" width="96" align="right" />
            <el-table-column label="点剧→看过" width="88" align="right">
              <template #default="{ row }">{{ percent(row.clickToPlay) }}</template>
            </el-table-column>
            <template #empty>
              <el-empty description="这个专题还没有成员剧" />
            </template>
          </el-table>
        </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.topbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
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

.badge {
  width: 72px;
  height: 96px;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  color: var(--yc-primary);
  background: color-mix(in srgb, var(--yc-primary) 10%, var(--yc-surface));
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

.draft-hint {
  margin-top: 12px;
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

.funnel-value {
  width: 76px;
  flex: none;
  font-size: 13px;
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.funnel-users {
  width: 64px;
  flex: none;
  font-size: 12px;
  color: var(--yc-ink-3);
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.rates {
  display: flex;
  gap: 12px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed var(--yc-line);
}

.rate {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 12px;
  background: var(--yc-surface-2);
  border-radius: 8px;
}

.rate-label {
  font-size: 12px;
  color: var(--yc-ink-3);
}

.rate strong {
  font-size: 18px;
  font-variant-numeric: tabular-nums;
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

.empty-chart {
  height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--yc-ink-3);
  font-size: 13px;
}

.member-bar {
  height: 8px;
  background: var(--yc-track);
  border-radius: 4px;
  overflow: hidden;
}

.member-bar i {
  display: block;
  height: 100%;
  background: color-mix(in srgb, var(--yc-primary) 70%, #fff);
  border-radius: 4px;
}

.drama-link {
  color: var(--yc-ink-1);
  text-decoration: none;
}

.drama-link:hover {
  color: var(--yc-primary);
}
</style>