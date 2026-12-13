<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { fetchSegments } from '../api/admin'
import type { SegmentsData } from '../api/types'
import { percent } from '../utils/dashboard'
import { formatUnlocks, formatYuan, windowLabel } from '../utils/segments'

/** 可选时间口径：0 表示全站累计（P12-01） */
const WINDOWS = [7, 30, 90, 0]

const route = useRoute()
const router = useRouter()

const days = ref(readDays(route.query.days))
const loading = ref(false)
const error = ref('')
const data = ref<SegmentsData | null>(null)

const summary = computed(() => data.value?.summary)
const tiers = computed(() => data.value?.tiers ?? [])
const behaviors = computed(() => data.value?.behaviors ?? [])
const isEmpty = computed(() => (summary.value?.users ?? 0) === 0)
const isWindow = computed(() => days.value > 0)

/** 行为群横条以人数最多的群为满宽，否则沉默群会把其他群挤成一条线 */
const maxBehavior = computed(() => Math.max(1, ...behaviors.value.map((b) => b.users)))

function readDays(raw: unknown): number {
  const value = Number(Array.isArray(raw) ? raw[0] : raw)
  return WINDOWS.includes(value) ? value : 0
}

function behaviorWidth(users: number): string {
  return `${Math.max(users > 0 ? 2 : 0, (users / maxBehavior.value) * 100)}%`
}

async function load() {
  loading.value = true
  error.value = ''
  try {
    data.value = await fetchSegments(days.value)
  } catch {
    data.value = null
    error.value = '加载失败，请稍后重试'
  } finally {
    loading.value = false
  }
}

/** 口径写进 URL，复制出去的链接看到的是同一段时间 */
function changeWindow(value: number) {
  days.value = value
  void router.replace({
    query: { ...route.query, days: value > 0 ? String(value) : undefined },
  })
  void load()
}

onMounted(load)
</script>

<template>
  <div v-loading="loading" class="page">
    <div class="topbar">
      <h2>用户分群</h2>
      <span class="muted">
        {{
          isWindow
            ? `${windowLabel(days)}内的注册、播放、解锁与支付，不含更早`
            : '全站累计口径，只统计正常用户（不含封禁与已注销）'
        }}
      </span>
      <span class="spacer" />
      <el-radio-group v-model="days" size="small" :disabled="loading" @change="changeWindow">
        <el-radio-button :value="7">近 7 天</el-radio-button>
        <el-radio-button :value="30">近 30 天</el-radio-button>
        <el-radio-button :value="90">近 90 天</el-radio-button>
        <el-radio-button :value="0">全站累计</el-radio-button>
      </el-radio-group>
    </div>

    <el-empty v-if="error" :description="error">
      <el-button @click="load">重试</el-button>
    </el-empty>

    <el-empty
      v-else-if="!loading && isEmpty"
      :description="isWindow ? `${windowLabel(days)}内还没有人注册或行动` : '还没有注册用户，分群暂无可算的数据'"
    />

    <template v-else-if="summary">
      <div class="cards">
        <div class="card">
          <span class="card-label">{{ isWindow ? '窗口内用户' : '注册用户' }}</span>
          <strong class="card-value">{{ summary.users }}</strong>
          <span class="card-tip">
            {{ isWindow ? '有注册、播放、解锁或支付' : '含从未行动的用户' }}
          </span>
        </div>
        <div class="card">
          <span class="card-label">付费用户</span>
          <strong class="card-value">{{ summary.payers }}</strong>
          <span class="card-tip">付费率 {{ percent(summary.payRate) }}</span>
        </div>
        <div class="card">
          <span class="card-label">ARPPU</span>
          <strong class="card-value">{{ formatYuan(summary.arppuCents) }}</strong>
          <span class="card-tip">已付总额 {{ formatYuan(summary.totalCents) }}</span>
        </div>
        <div class="card">
          <span class="card-label">ARPU</span>
          <strong class="card-value">{{ formatYuan(summary.arpuCents) }}</strong>
          <span class="card-tip">分母是{{ isWindow ? '窗口内用户' : '全部注册用户' }}</span>
        </div>
        <div class="card">
          <span class="card-label">人均解锁</span>
          <strong class="card-value">{{ formatUnlocks(summary.avgUnlocks) }}</strong>
          <span class="card-tip">集 / 人，含 0 解锁</span>
        </div>
        <div v-if="isWindow" class="card">
          <span class="card-label">新增注册</span>
          <strong class="card-value">{{ summary.newUsers }}</strong>
          <span class="card-tip">只算这段时间注册的</span>
        </div>
        <div v-if="isWindow" class="card">
          <span class="card-label">首充用户</span>
          <strong class="card-value">{{ summary.firstPayers }}</strong>
          <span class="card-tip">占付费用户 {{ percent(summary.firstPayRate) }}</span>
        </div>
      </div>

      <div class="panel">
        <div class="panel-head">
          <h3>{{ isWindow ? '窗口内充值档位' : '累计充值档位' }}</h3>
          <span class="muted">
            {{
              isWindow
                ? '按每个用户这段时间的已支付总额分档，不看向余额'
                : '按每个用户的历史已支付总额分档，不看向余额'
            }}
          </span>
        </div>
        <el-table :data="tiers" border stripe>
          <el-table-column prop="label" label="档位" min-width="130" />
          <el-table-column prop="users" label="人数" width="100" align="right" />
          <el-table-column label="人数占比" width="110" align="right">
            <template #default="{ row }">{{ percent(row.share) }}</template>
          </el-table-column>
          <el-table-column :label="isWindow ? '窗口内充值' : '累计充值'" width="130" align="right">
            <template #default="{ row }">{{ formatYuan(row.cents) }}</template>
          </el-table-column>
          <el-table-column label="收入占比" width="110" align="right">
            <template #default="{ row }">{{ percent(row.revenueShare) }}</template>
          </el-table-column>
          <el-table-column label="人均解锁" width="110" align="right">
            <template #default="{ row }">{{ formatUnlocks(row.avgUnlocks) }}</template>
          </el-table-column>
          <template #empty>
            <el-empty description="还没有数据" />
          </template>
        </el-table>
      </div>

      <div class="panel">
        <div class="panel-head">
          <h3>付费行为分群</h3>
          <span class="muted">五群互斥，按「是否充值 / 是否看过 / 解锁几集」依次判定</span>
        </div>
        <div class="seg-list">
          <div
            v-for="row in behaviors"
            :key="row.key"
            class="seg-row"
            :class="{ warn: row.key === 'topup_idle' }"
          >
            <span class="seg-label">{{ row.label }}</span>
            <div class="seg-bar">
              <i :style="{ width: behaviorWidth(row.users) }" />
            </div>
            <span class="seg-users">{{ row.users }} 人</span>
            <span class="seg-share">{{ percent(row.share) }}</span>
            <span class="seg-money">{{ formatYuan(row.cents) }}</span>
            <span class="seg-unlocks">人均 {{ formatUnlocks(row.avgUnlocks) }} 集</span>
          </div>
        </div>
        <p v-if="behaviors.length" class="hint">
          「充值未消费」是付了钱却一集都没解锁的人，余额在沉淀；这群人的占比升高时，先查付费墙的引导文案与可解锁的剧够不够。
        </p>
      </div>
    </template>
  </div>
</template>

<style scoped>
.page {
  padding: 20px 24px;
}

.topbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 14px;
}

.topbar h2 {
  margin: 0;
  font-size: 18px;
}

.spacer {
  flex: 1;
}

.muted {
  color: #8a8f99;
  font-size: 12px;
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(168px, 1fr));
  gap: 12px;
  margin-bottom: 14px;
}

.card {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 14px 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}

.card-label {
  font-size: 12px;
  color: #8a8f99;
}

.card-value {
  font-size: 24px;
  line-height: 1.2;
  font-variant-numeric: tabular-nums;
}

.card-tip {
  font-size: 12px;
  color: #a8adb8;
}

.panel {
  margin-bottom: 14px;
  padding: 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.panel-head h3 {
  margin: 0;
  font-size: 15px;
}

.seg-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0;
}

.seg-label {
  width: 150px;
  flex: none;
  font-size: 13px;
  color: #4b5163;
}

.seg-bar {
  flex: 1;
  height: 14px;
  background: #f2f4f8;
  border-radius: 7px;
  overflow: hidden;
}

.seg-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #7f9bff, #3f5fe0);
  border-radius: 7px;
  transition: width 0.25s ease;
}

.seg-row.warn .seg-bar i {
  background: linear-gradient(90deg, #f5b658, #e08b1f);
}

.seg-users {
  width: 62px;
  flex: none;
  font-size: 13px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.seg-share {
  width: 58px;
  flex: none;
  font-size: 12px;
  color: #8a8f99;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.seg-money {
  width: 90px;
  flex: none;
  font-size: 12px;
  color: #4b5163;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.seg-unlocks {
  width: 92px;
  flex: none;
  font-size: 12px;
  color: #8a8f99;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.hint {
  margin: 10px 0 0;
  font-size: 12px;
  color: #8a8f99;
  line-height: 1.6;
}
</style>