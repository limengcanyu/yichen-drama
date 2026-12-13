<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchDramaFunnel, fetchDramaInsight } from '../api/admin'
import type { DramaInsightData, EpisodeInsight, FunnelData } from '../api/types'
import { axisLabels, linePoints, niceMax, percent } from '../utils/dashboard'
import { barWidth, dropFromPrev, episodeBadge, funnelWidth } from '../utils/dramaInsight'
import { dramaStatus } from '../utils/status'

const route = useRoute()
const router = useRouter()
const dramaId = Number(route.params.id)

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
const line = computed(() => linePoints(values.value, CHART_WIDTH, CHART_HEIGHT))
const area = computed(() =>
  line.value ? `0,${CHART_HEIGHT} ${line.value} ${CHART_WIDTH},${CHART_HEIGHT}` : '',
)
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
      <el-radio-group v-if="!error" v-model="days" size="small" :disabled="loading" @change="load">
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
        <div class="cover">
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

      <div class="cards">
        <div class="card">
          <span class="card-label">观看人数</span>
          <strong class="card-value">{{ summary?.users ?? 0 }}</strong>
          <span class="card-sub">按用户去重</span>
        </div>
        <div class="card">
          <span class="card-label">播放次数</span>
          <strong class="card-value">{{ summary?.plays ?? 0 }}</strong>
          <span class="card-sub">会话数，30 分钟合并</span>
        </div>
        <div class="card">
          <span class="card-label">播放集数</span>
          <strong class="card-value">{{ summary?.episodes ?? 0 }}</strong>
          <span class="card-sub">用户 × 集</span>
        </div>
        <div class="card">
          <span class="card-label">完播率</span>
          <strong class="card-value">{{ percent(summary?.finishRate) }}</strong>
          <span class="card-sub">{{ summary?.finishes ?? 0 }} 次完播</span>
        </div>
        <div class="card">
          <span class="card-label">解锁集数</span>
          <strong class="card-value">{{ summary?.unlocks ?? 0 }}</strong>
          <span class="card-sub">金币解锁</span>
        </div>
        <div class="card">
          <span class="card-label">平均进度</span>
          <strong class="card-value">{{ percent(summary?.avgProgress) }}</strong>
          <span class="card-sub">位置 / 时长均值</span>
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
              <span>0</span>
            </div>
            <svg
              class="chart"
              :viewBox="`0 0 ${CHART_WIDTH} ${CHART_HEIGHT}`"
              preserveAspectRatio="none"
              role="img"
              :aria-label="`${metricLabel}每日趋势`"
            >
              <line :x1="0" :y1="CHART_HEIGHT" :x2="CHART_WIDTH" :y2="CHART_HEIGHT" class="axis" />
              <line :x1="0" :y1="0" :x2="CHART_WIDTH" :y2="0" class="grid" />
              <line :x1="0" :y1="CHART_HEIGHT / 2" :x2="CHART_WIDTH" :y2="CHART_HEIGHT / 2" class="grid" />
              <polygon v-if="area" :points="area" class="area" />
              <polyline :points="line" class="line" />
            </svg>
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
              <i :class="{ paid: !row.free }" :style="{ width: barWidth(row.reachRate) }" />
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
        <el-table :data="episodes" border stripe>
          <el-table-column prop="no" label="集" width="70" />
          <el-table-column label="类型" width="100">
            <template #default="{ row }">
              <el-tag size="small" :type="episodeBadge(row).type">{{ episodeBadge(row).text }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="plays" label="播放次数" width="100" align="right" />
          <el-table-column prop="users" label="观看人数" width="100" align="right" />
          <el-table-column prop="finishes" label="完播" width="90" align="right" />
          <el-table-column label="完播率" width="100" align="right">
            <template #default="{ row }">{{ percent(row.finishRate) }}</template>
          </el-table-column>
          <el-table-column label="平均进度" width="110" align="right">
            <template #default="{ row }">{{ percent(row.avgProgress) }}</template>
          </el-table-column>
          <el-table-column prop="unlocks" label="解锁" width="90" align="right" />
          <el-table-column label="到达率" min-width="120" align="right">
            <template #default="{ row }">{{ percent(row.reachRate) }}</template>
          </el-table-column>
          <template #empty>
            <el-empty description="还没有分集" />
          </template>
        </el-table>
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
  color: #4b5163;
}

.funnel-bar {
  flex: 1;
  height: 14px;
  background: #f2f4f8;
  border-radius: 7px;
  overflow: hidden;
}

.funnel-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #6d8dff, #3f5fe0);
  border-radius: 7px;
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
  color: #8a8f99;
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.funnel-lost {
  width: 52px;
  flex: none;
  font-size: 12px;
  color: #e05252;
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.page {
  padding: 20px 24px;
}

.topbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}

.spacer {
  flex: 1;
}

.hero {
  display: flex;
  gap: 16px;
  padding: 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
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
  background: #f4f6fa;
  color: #b6bcc8;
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
}

.muted {
  color: #8a8f99;
  font-size: 12px;
  margin: 8px 0 0;
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(152px, 1fr));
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
  gap: 12px;
  margin-bottom: 12px;
}

.panel-head h3 {
  margin: 0;
  font-size: 15px;
}

.chart-wrap {
  display: flex;
  gap: 8px;
}

.y-axis {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  width: 56px;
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
  stroke: #4e7df2;
  stroke-width: 2;
  vector-effect: non-scaling-stroke;
  stroke-linejoin: round;
}

.area {
  fill: rgba(78, 125, 242, 0.08);
}

.x-axis {
  display: flex;
  justify-content: space-between;
  margin: 6px 0 0 64px;
  color: #a8adb8;
  font-size: 11px;
}

.chart-foot {
  margin: 6px 0 0 64px;
  color: #a8adb8;
  font-size: 11px;
}

.empty-chart {
  height: 120px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #a8adb8;
  font-size: 13px;
  background: repeating-linear-gradient(0deg, #fff, #fff 39px, #f4f6fa 40px);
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
  color: #5c6370;
  font-variant-numeric: tabular-nums;
}

.ep-badge {
  flex: none;
  width: 76px;
  text-align: center;
}

.ep-bar {
  flex: 1;
  height: 10px;
  background: #f2f4f9;
  border-radius: 5px;
  overflow: hidden;
}

.ep-bar i {
  display: block;
  height: 100%;
  border-radius: 5px;
  background: linear-gradient(90deg, #6f9bf5, #4e7df2);
  transition: width 0.2s ease;
}

.ep-bar i.paid {
  background: linear-gradient(90deg, #f0c469, #dca32f);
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
  color: #8a8f99;
  font-variant-numeric: tabular-nums;
}

.ep-drop {
  width: 64px;
  flex: none;
  text-align: right;
  color: #e34d59;
  font-variant-numeric: tabular-nums;
}

.ep-drop.placeholder {
  visibility: hidden;
}
</style>