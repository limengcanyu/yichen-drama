<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { fetchSegmentMembers, fetchSegments, fetchUserPhone } from '../api/admin'
import type { SegmentMember, SegmentsData } from '../api/types'
import { useAdminAuthStore } from '../stores/adminAuth'
import { percent } from '../utils/dashboard'
import { formatTime } from '../utils/format'
import { formatUnlocks, formatYuan, segmentLabel, windowLabel } from '../utils/segments'
import AppIcon from '../components/AppIcon.vue'

/** 可选时间口径：0 表示全站累计（P12-01） */
const WINDOWS = [7, 30, 90, 0]

const route = useRoute()
const router = useRouter()
const auth = useAdminAuthStore()

const days = ref(readDays(route.query.days))
const loading = ref(false)
const error = ref('')
const data = ref<SegmentsData | null>(null)

const summary = computed(() => data.value?.summary)
const tiers = computed(() => data.value?.tiers ?? [])
const behaviors = computed(() => data.value?.behaviors ?? [])
const isEmpty = computed(() => (summary.value?.users ?? 0) === 0)
const isWindow = computed(() => days.value > 0)

/** 只有超管能看完整手机号，后端也会再校验一次（P12-02） */
const isSuper = computed(() => auth.user?.role === 'SUPER_ADMIN')

const drawerOpen = ref(false)
const drawerKey = ref('')
const membersLoading = ref(false)
const membersError = ref('')
const members = ref<SegmentMember[]>([])
const membersTotal = ref(0)
const membersPage = ref(1)
const MEMBERS_SIZE = 20
/** 已揭开明文的行；关掉抽屉即丢弃，不在页面里留存 */
const revealedPhones = ref<Record<number, string>>({})
const revealing = ref(0)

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

/** 口径写进 URL，复制出去的链接看到的是同一段时间。
    el-radio-group 的 change 回调给的是 string | number | boolean | undefined，
    ElRadioButton 按需注册后类型收窄到这里，用 Number() 折算回天数的 0/7/30/90。 */
function changeWindow(value: string | number | boolean | undefined) {
  const next = Number(value) || 0
  days.value = next
  void router.replace({
    query: { ...route.query, days: next > 0 ? String(next) : undefined },
  })
  void load()
}

function openMembers(key: string) {
  drawerKey.value = key
  revealedPhones.value = {}
  members.value = []
  membersTotal.value = 0
  drawerOpen.value = true
  void loadMembers(1)
}

async function loadMembers(page: number) {
  membersLoading.value = true
  membersError.value = ''
  try {
    const result = await fetchSegmentMembers({
      segment: drawerKey.value,
      days: days.value,
      page,
      size: MEMBERS_SIZE,
    })
    members.value = result.list
    membersTotal.value = result.total
    membersPage.value = result.page
  } catch {
    membersError.value = '名单加载失败，请稍后重试'
  } finally {
    membersLoading.value = false
  }
}

function phoneText(row: SegmentMember): string {
  return revealedPhones.value[row.uid] ?? row.phoneMasked ?? '—'
}

async function revealPhone(row: SegmentMember) {
  if (revealedPhones.value[row.uid]) return
  revealing.value = row.uid
  try {
    const result = await fetchUserPhone(row.uid)
    revealedPhones.value = { ...revealedPhones.value, [row.uid]: result.phone }
    ElMessage.success('已显示完整手机号，本次查看已记入操作日志')
  } catch {
    ElMessage.error('暂时拿不到完整手机号')
  } finally {
    revealing.value = 0
  }
}

function formatMoment(value: string | null | undefined): string {
  if (!value) return '—'
  const ms = new Date(value).getTime()
  return Number.isNaN(ms) ? '—' : formatTime(ms)
}

function statusText(status: number): string {
  return status === 2 ? '已封禁' : '正常'
}

onMounted(load)
</script>

<template>
  <div v-loading="loading" class="page">
    <div class="page-head">
      <div>
        <h2>用户分群</h2>
        <p class="muted">
          {{
            isWindow
              ? `${windowLabel(days)}内的注册、播放、解锁与支付，不含更早`
              : '全站累计口径，只统计正常用户（不含封禁与已注销）'
          }}
        </p>
      </div>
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
      <div class="cards" :class="{ 'cards-five': !isWindow }">
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="users" :size="17" /></span>
          <div class="stat-body">
            <span class="stat-label">{{ isWindow ? '窗口内用户' : '注册用户' }}</span>
            <strong class="stat-value">{{ summary.users }}</strong>
            <span class="stat-sub">{{ isWindow ? '有注册、播放、解锁或支付' : '含从未行动的用户' }}</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon tone-warning"><AppIcon name="wallet" :size="17" /></span>
          <div class="stat-body">
            <span class="stat-label">付费用户</span>
            <strong class="stat-value">{{ summary.payers }}</strong>
            <span class="stat-sub">
              付费率 {{ percent(summary.payRate) }}
              <template v-if="isWindow"> · 首充 {{ summary.firstPayers }} 人（{{ percent(summary.firstPayRate) }}）</template>
            </span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="chart" :size="17" /></span>
          <div class="stat-body">
            <span class="stat-label">ARPPU</span>
            <strong class="stat-value">{{ formatYuan(summary.arppuCents) }}</strong>
            <span class="stat-sub">已付总额 {{ formatYuan(summary.totalCents) }}</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon"><AppIcon name="chart" :size="17" /></span>
          <div class="stat-body">
            <span class="stat-label">ARPU</span>
            <strong class="stat-value">{{ formatYuan(summary.arpuCents) }}</strong>
            <span class="stat-sub">分母是{{ isWindow ? '窗口内用户' : '全部注册用户' }}</span>
          </div>
        </div>
        <div class="card stat">
          <span class="stat-icon tone-success"><AppIcon name="unlock" :size="17" /></span>
          <div class="stat-body">
            <span class="stat-label">人均解锁</span>
            <strong class="stat-value">{{ formatUnlocks(summary.avgUnlocks) }}</strong>
            <span class="stat-sub">集 / 人，含 0 解锁</span>
          </div>
        </div>
        <div v-if="isWindow" class="card stat">
          <span class="stat-icon tone-success"><AppIcon name="user-plus" :size="17" /></span>
          <div class="stat-body">
            <span class="stat-label">新增注册</span>
            <strong class="stat-value">{{ summary.newUsers }}</strong>
            <span class="stat-sub">只算这段时间注册的</span>
          </div>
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
        <el-table :data="tiers" class="seg-table">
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
          <el-table-column label="操作" width="90" align="center">
            <template #default="{ row }">
              <el-button size="small" class="ops-btn" @click="openMembers(row.key)">看名单</el-button>
            </template>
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
            <el-button size="small" class="ops-btn" @click="openMembers(row.key)">看名单</el-button>
          </div>
        </div>
        <p v-if="behaviors.length" class="hint">
          「充值未消费」是付了钱却一集都没解锁的人，余额在沉淀；这群人的占比升高时，先查付费墙的引导文案与可解锁的剧够不够。
        </p>
      </div>
    </template>

    <el-drawer
      v-model="drawerOpen"
      :title="`${segmentLabel(drawerKey)} · ${windowLabel(days)}`"
      size="1040px"
    >
      <p class="drawer-hint">
        名单口径与分群页完全一致，共 {{ membersTotal }} 人。手机号默认脱敏，完整号仅超管可查，查看会记入操作日志。
      </p>
      <el-empty v-if="membersError" :description="membersError">
        <el-button @click="loadMembers(membersPage)">重试</el-button>
      </el-empty>
      <template v-else>
        <el-table v-loading="membersLoading" :data="members" size="small">
          <el-table-column label="用户" min-width="130">
            <template #default="{ row }">
              <div class="member-name">{{ row.nickname || '未命名' }}</div>
              <div class="member-uid">#{{ row.uid }}</div>
            </template>
          </el-table-column>
          <el-table-column label="手机号" min-width="160">
            <template #default="{ row }">
              <span class="phone">{{ phoneText(row) }}</span>
              <el-button
                v-if="isSuper && !revealedPhones[row.uid]"
                link
                type="primary"
                size="small"
                :loading="revealing === row.uid"
                @click="revealPhone(row)"
              >
                完整号
              </el-button>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="70">
            <template #default="{ row }">{{ statusText(row.status) }}</template>
          </el-table-column>
          <el-table-column label="注册时间" width="130">
            <template #default="{ row }">{{ formatMoment(row.registeredAt) }}</template>
          </el-table-column>
          <el-table-column :label="isWindow ? '窗口内充值' : '累计充值'" width="100" align="right">
            <template #default="{ row }">{{ formatYuan(row.windowCents) }}</template>
          </el-table-column>
          <el-table-column v-if="isWindow" label="累计充值" width="100" align="right">
            <template #default="{ row }">{{ formatYuan(row.totalCents) }}</template>
          </el-table-column>
          <el-table-column :label="isWindow ? '窗口内解锁' : '解锁集数'" width="95" align="right">
            <template #default="{ row }">{{ row.windowUnlocks }}</template>
          </el-table-column>
          <el-table-column v-if="isWindow" label="累计解锁" width="85" align="right">
            <template #default="{ row }">{{ row.totalUnlocks }}</template>
          </el-table-column>
          <el-table-column label="最后播放" width="130">
            <template #default="{ row }">{{ formatMoment(row.lastPlayAt) }}</template>
          </el-table-column>
          <template #empty>
            <el-empty :description="isWindow ? `${windowLabel(days)}内这一群没有人` : '这一群没有人'" />
          </template>
        </el-table>
        <div v-if="membersTotal > MEMBERS_SIZE" class="drawer-pager">
          <el-pagination
            layout="prev, pager, next"
            :total="membersTotal"
            :page-size="MEMBERS_SIZE"
            :current-page="membersPage"
            @current-change="loadMembers"
          />
        </div>
      </template>
    </el-drawer>
  </div>
</template>

<style scoped>
.page-head {
  align-items: center;
}

.cards {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

/* 全站口径只有五张卡，五列排一行，避免第二行空一格 */
.cards.cards-five {
  grid-template-columns: repeat(5, minmax(0, 1fr));
}

/* 五张卡在窄屏拆成 3 + 2：保持三列等宽，第二行两张跟在第一行的列宽上。
   早先试过 flex-wrap 让第二行两张撑满，结果上排 208、下排 319，两排像两套卡片；
   右下角留一格空比「宽度对不上」好看。 */
@media (max-width: 1200px) {
  .cards.cards-five {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

@media (max-width: 900px) {
  .cards {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.seg-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 8px;
  margin: 0 -8px;
  border-radius: var(--yc-radius-sm);
  transition: background 0.15s;
}

.seg-row:hover {
  background: var(--yc-surface-2);
}

.seg-row + .seg-row {
  border-top: 1px solid var(--yc-border);
}

.seg-label {
  flex: none;
  width: 150px;
  font-size: 13px;
  color: var(--yc-ink-2);
}

.seg-bar {
  flex: 1;
  height: 8px;
  background: var(--yc-surface-2);
  border-radius: 4px;
  overflow: hidden;
}

.seg-bar i {
  display: block;
  height: 100%;
  background: var(--yc-primary);
  border-radius: 4px;
  transition: width 0.25s ease;
}

.seg-row.warn .seg-bar i {
  background: var(--yc-warning);
}

.seg-users {
  flex: none;
  width: 62px;
  font-size: 13px;
  font-weight: 600;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.seg-share {
  flex: none;
  width: 58px;
  color: var(--yc-ink-3);
  font-size: 12px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.seg-money {
  flex: none;
  width: 90px;
  color: var(--yc-ink-2);
  font-size: 12px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.seg-unlocks {
  flex: none;
  width: 92px;
  color: var(--yc-ink-3);
  font-size: 12px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.hint {
  margin: 12px 0 0;
  padding-top: 12px;
  border-top: 1px dashed var(--yc-border);
  color: var(--yc-ink-3);
  font-size: 12px;
  line-height: 1.7;
}

.drawer-hint {
  margin: 0 0 14px;
  padding: 10px 12px;
  background: var(--yc-primary-weak);
  border-radius: var(--yc-radius-sm);
  color: var(--yc-ink-2);
  font-size: 12px;
  line-height: 1.6;
}

.member-name {
  color: var(--yc-ink);
  font-size: 13px;
}

.member-uid {
  color: var(--yc-ink-3);
  font-size: 12px;
  font-variant-numeric: tabular-nums;
}

.phone {
  margin-right: 6px;
  font-variant-numeric: tabular-nums;
}

.drawer-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
