<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { listCoinFlows, listOrders, listReconcileDiffs, listReconcileRuns } from '../api/admin'
import type { AdminDiff, AdminFlow, AdminOrder, AdminRun } from '../api/types'
import { formatTime } from '../utils/format'
import { bizTypeLabel, diffStatus, diffTypeLabel, money, orderStatus, signedCoins } from '../utils/insight'
import { useTableFill } from '../composables/useTableFill'

const tab = ref<'orders' | 'flows' | 'diffs'>('orders')

const { wrap: orderWrap, height: orderHeight } = useTableFill()
const { wrap: flowWrap, height: flowHeight } = useTableFill()
const { wrap: diffWrap, height: diffHeight } = useTableFill()

// 三个页签各自持有筛选与分页，切换页签不丢已输入的条件
const orderQuery = reactive({
  status: undefined as number | undefined,
  channel: '',
  keyword: '',
  range: [] as string[],
  page: 1,
  size: 20,
})
const orderRows = ref<AdminOrder[]>([])
const orderTotal = ref(0)
const orderLoading = ref(false)

const flowQuery = reactive({
  uid: undefined as number | undefined,
  bizType: '',
  range: [] as string[],
  page: 1,
  size: 20,
})
const flowRows = ref<AdminFlow[]>([])
const flowTotal = ref(0)
const flowLoading = ref(false)

const diffQuery = reactive({
  bizDate: yesterday(),
  status: undefined as number | undefined,
  type: '',
  page: 1,
  size: 20,
})
const diffRows = ref<AdminDiff[]>([])
const diffTotal = ref(0)
const diffLoading = ref(false)

const runs = ref<AdminRun[]>([])
const runsLoading = ref(false)

function yesterday(): string {
  const d = new Date()
  d.setDate(d.getDate() - 1)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

function rangeParams(range: string[]) {
  if (!range || range.length !== 2) return {}
  return { dateFrom: range[0], dateTo: range[1] }
}

async function loadOrders() {
  orderLoading.value = true
  try {
    const page = await listOrders({
      status: orderQuery.status,
      channel: orderQuery.channel || undefined,
      keyword: orderQuery.keyword.trim() || undefined,
      ...rangeParams(orderQuery.range),
      page: orderQuery.page,
      size: orderQuery.size,
    })
    orderRows.value = page.list
    orderTotal.value = page.total
  } finally {
    orderLoading.value = false
  }
}

async function loadFlows() {
  flowLoading.value = true
  try {
    const page = await listCoinFlows({
      uid: flowQuery.uid,
      bizType: flowQuery.bizType || undefined,
      ...rangeParams(flowQuery.range),
      page: flowQuery.page,
      size: flowQuery.size,
    })
    flowRows.value = page.list
    flowTotal.value = page.total
  } finally {
    flowLoading.value = false
  }
}

async function loadDiffs() {
  diffLoading.value = true
  try {
    const page = await listReconcileDiffs({
      bizDate: diffQuery.bizDate || undefined,
      status: diffQuery.status,
      type: diffQuery.type || undefined,
      page: diffQuery.page,
      size: diffQuery.size,
    })
    diffRows.value = page.list
    diffTotal.value = page.total
  } finally {
    diffLoading.value = false
  }
}

async function loadRuns() {
  runsLoading.value = true
  try {
    runs.value = await listReconcileRuns(5)
  } finally {
    runsLoading.value = false
  }
}

function searchOrders() {
  orderQuery.page = 1
  loadOrders()
}

function resetOrders() {
  orderQuery.status = undefined
  orderQuery.channel = ''
  orderQuery.keyword = ''
  orderQuery.range = []
  orderQuery.page = 1
  loadOrders()
}

function searchFlows() {
  flowQuery.page = 1
  loadFlows()
}

function resetFlows() {
  flowQuery.uid = undefined
  flowQuery.bizType = ''
  flowQuery.range = []
  flowQuery.page = 1
  loadFlows()
}

function searchDiffs() {
  diffQuery.page = 1
  loadDiffs()
}

function resetDiffs() {
  diffQuery.bizDate = yesterday()
  diffQuery.status = undefined
  diffQuery.type = ''
  diffQuery.page = 1
  loadDiffs()
}

function userCell(uid?: number, phone?: string) {
  return phone ? `${phone}（${uid}）` : uid == null ? '—' : String(uid)
}

onMounted(() => {
  loadOrders()
  loadFlows()
  loadDiffs()
  loadRuns()
})
</script>

<template>
  <div class="page page--fill">
    <div class="page-head">
      <div>
        <h2>订单与流水</h2>
        <p class="muted">只读查询；金额单位为分转元，手机号已脱敏。</p>
      </div>
    </div>

    <div class="panel tabs-panel panel-fill">
      <el-tabs v-model="tab">
        <el-tab-pane label="充值订单" name="orders">
          <div class="toolbar">
            <el-select v-model="orderQuery.status" placeholder="全部状态" clearable style="width: 130px">
              <el-option label="待支付" :value="0" />
              <el-option label="已支付" :value="1" />
              <el-option label="已关闭" :value="2" />
            </el-select>
            <el-select v-model="orderQuery.channel" placeholder="全部渠道" clearable style="width: 130px">
              <el-option label="MOCK" value="MOCK" />
              <el-option label="WXPAY" value="WXPAY" />
              <el-option label="ALIPAY" value="ALIPAY" />
            </el-select>
            <el-input
              v-model="orderQuery.keyword"
              placeholder="订单号或用户 ID"
              clearable
              style="width: 200px"
              @keyup.enter="searchOrders"
            />
            <el-date-picker
              v-model="orderQuery.range"
              type="daterange"
              value-format="YYYY-MM-DD"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              style="width: 260px"
            />
            <el-button type="primary" @click="searchOrders">查询</el-button>
            <el-button @click="resetOrders">重置</el-button>
          </div>

          <div class="table-wrap" ref="orderWrap">
          <el-table :height="orderHeight" v-loading="orderLoading" :data="orderRows">
            <el-table-column label="订单号" min-width="190" show-overflow-tooltip>
              <template #default="{ row }">
                <span class="order-no">{{ row.orderNo }}</span>
              </template>
            </el-table-column>
            <el-table-column label="用户" min-width="140">
              <template #default="{ row }">{{ userCell(row.uid, row.phone) }}</template>
            </el-table-column>
            <el-table-column label="金额" min-width="104" align="right">
              <template #default="{ row }">
                <div class="money-cell">
                  <span>{{ money(row.amountCents) }}</span>
                  <span class="money-sub">{{ row.coins }} 金币</span>
                </div>
              </template>
            </el-table-column>
            <el-table-column prop="channel" label="渠道" width="78" />
            <el-table-column label="状态" width="92">
              <template #default="{ row }">
                <el-tag :type="orderStatus(row.status).type" disable-transitions>
                  {{ orderStatus(row.status).label }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="下单时间" min-width="138">
              <template #default="{ row }"><span class="col-time">{{ formatTime(row.createdAt) }}</span></template>
            </el-table-column>
            <el-table-column label="支付时间" min-width="138">
              <template #default="{ row }"><span class="col-time">{{ formatTime(row.paidAt) }}</span></template>
            </el-table-column>
            <el-table-column prop="channelNo" label="渠道流水号" min-width="110" show-overflow-tooltip />
            <template #empty>
              <el-empty description="没有符合条件的订单" />
            </template>
          </el-table>
          </div>

          <el-pagination
            class="pager"
            layout="total, prev, pager, next, sizes"
            :total="orderTotal"
            v-model:current-page="orderQuery.page"
            v-model:page-size="orderQuery.size"
            :page-sizes="[10, 20, 50]"
            @current-change="loadOrders"
            @size-change="searchOrders"
          />
        </el-tab-pane>

        <el-tab-pane label="金币流水" name="flows">
          <div class="toolbar">
            <el-input
              v-model.number="flowQuery.uid"
              placeholder="用户 ID"
              clearable
              style="width: 150px"
              @keyup.enter="searchFlows"
            />
            <el-select v-model="flowQuery.bizType" placeholder="全部类型" clearable style="width: 150px">
              <el-option label="注册赠币" value="REGISTER_GIFT" />
              <el-option label="解锁单集" value="EPISODE_UNLOCK" />
              <el-option label="充值" value="RECHARGE" />
            </el-select>
            <el-date-picker
              v-model="flowQuery.range"
              type="daterange"
              value-format="YYYY-MM-DD"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              style="width: 260px"
            />
            <el-button type="primary" @click="searchFlows">查询</el-button>
            <el-button @click="resetFlows">重置</el-button>
          </div>

          <div class="table-wrap" ref="flowWrap">
          <el-table :height="flowHeight" v-loading="flowLoading" :data="flowRows">
            <el-table-column label="时间" min-width="150">
              <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="用户" min-width="150">
              <template #default="{ row }">{{ userCell(row.uid, row.phone) }}</template>
            </el-table-column>
            <el-table-column label="类型" width="108">
              <template #default="{ row }">{{ bizTypeLabel(row.bizType) }}</template>
            </el-table-column>
            <el-table-column label="业务引用" min-width="160" show-overflow-tooltip>
              <template #default="{ row }">{{ row.bizId || '—' }}</template>
            </el-table-column>
            <el-table-column label="变动" min-width="100" align="right">
              <template #default="{ row }">
                <span :class="row.amount > 0 ? 'plus' : row.amount < 0 ? 'minus' : ''">
                  {{ signedCoins(row.amount) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="变动后余额" min-width="112" align="right">
              <template #default="{ row }">{{ row.balanceAfter }}</template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
            <template #empty>
              <el-empty description="没有符合条件的流水" />
            </template>
          </el-table>
          </div>

          <el-pagination
            class="pager"
            layout="total, prev, pager, next, sizes"
            :total="flowTotal"
            v-model:current-page="flowQuery.page"
            v-model:page-size="flowQuery.size"
            :page-sizes="[10, 20, 50]"
            @current-change="loadFlows"
            @size-change="searchFlows"
          />
        </el-tab-pane>

        <el-tab-pane label="对账差异" name="diffs">
          <div class="run-bar">
            <span class="muted">最近对账批次：</span>
            <template v-if="runs.length">
              <el-tag
                v-for="run in runs"
                :key="run.id"
                :type="run.diffs > 0 ? 'danger' : 'success'"
                disable-transitions
                class="run-tag"
              >
                {{ run.bizDate }} · 订单 {{ run.ordersChecked }} / 流水 {{ run.flowsChecked }} / 账户
                {{ run.accountsChecked }} · 差异 {{ run.diffs }}
              </el-tag>
            </template>
            <span v-else-if="!runsLoading" class="muted">还没有跑过对账</span>
          </div>

          <div class="toolbar">
            <el-date-picker
              v-model="diffQuery.bizDate"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="业务日"
              style="width: 150px"
            />
            <el-select v-model="diffQuery.status" placeholder="全部状态" clearable style="width: 130px">
              <el-option label="待处理" :value="0" />
              <el-option label="已处理" :value="1" />
              <el-option label="已忽略" :value="2" />
            </el-select>
            <el-select v-model="diffQuery.type" placeholder="全部类型" clearable style="width: 230px">
              <el-option label="订单已支付但未发币" value="ORDER_WITHOUT_COIN" />
              <el-option label="充值流水找不到已支付订单" value="COIN_WITHOUT_ORDER" />
              <el-option label="订单金币与流水金额不一致" value="AMOUNT_MISMATCH" />
              <el-option label="账户余额与流水合计不一致" value="BALANCE_MISMATCH" />
            </el-select>
            <el-button type="primary" @click="searchDiffs">查询</el-button>
            <el-button @click="resetDiffs">重置</el-button>
          </div>

          <div class="table-wrap" ref="diffWrap">
          <el-table :height="diffHeight" v-loading="diffLoading" :data="diffRows">
            <el-table-column prop="bizDate" label="业务日" width="96" />
            <el-table-column label="类型" min-width="170">
              <template #default="{ row }">{{ diffTypeLabel(row.diffType, row.typeLabel) }}</template>
            </el-table-column>
            <el-table-column prop="refKey" label="引用" min-width="120" show-overflow-tooltip />
            <el-table-column label="用户" min-width="140">
              <template #default="{ row }">{{ userCell(row.uid, row.phone) }}</template>
            </el-table-column>
            <el-table-column label="应有值" width="78" align="right">
              <template #default="{ row }">{{ row.expected ?? '—' }}</template>
            </el-table-column>
            <el-table-column label="实际值" width="78" align="right">
              <template #default="{ row }">
                <span :class="row.expected !== row.actual ? 'minus' : ''">{{ row.actual ?? '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="detail" label="说明" min-width="170" show-overflow-tooltip />
            <el-table-column label="状态" width="88">
              <template #default="{ row }">
                <el-tag :type="diffStatus(row.status).type" disable-transitions>
                  {{ diffStatus(row.status).label }}
                </el-tag>
              </template>
            </el-table-column>
            <template #empty>
              <el-empty description="这一天没有对账差异" />
            </template>
          </el-table>
          </div>

          <el-pagination
            class="pager"
            layout="total, prev, pager, next, sizes"
            :total="diffTotal"
            v-model:current-page="diffQuery.page"
            v-model:page-size="diffQuery.size"
            :page-sizes="[10, 20, 50]"
            @current-change="loadDiffs"
            @size-change="searchDiffs"
          />

          <p class="muted note">差异需人工核对后走补偿流程，本页不支持直接改账。</p>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<style scoped>
.money-cell {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  line-height: 1.35;
}

.money-sub {
  font-size: 11px;
  color: var(--yc-ink-3);
  font-variant-numeric: tabular-nums;
}

.tabs-panel {
  padding-top: 6px;
}

.tabs-panel :deep(.el-tabs__header) {
  margin-bottom: 16px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}

.toolbar :deep(.el-date-editor) {
  flex: none;
}

.toolbar .el-button + .el-button {
  margin-left: 0;
}

.run-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.run-tag {
  font-variant-numeric: tabular-nums;
}

.plus {
  color: var(--yc-success);
  font-weight: 600;
}

.minus {
  color: var(--yc-danger);
  font-weight: 600;
}

.note {
  margin-top: 10px;
  color: var(--yc-ink-3);
  font-size: 12px;
}

/* 订单号是 22 位的机器号：用等宽小字排，既能一行读完，也不会跟旁边的金额、状态抢注意力 */
.order-no {
  font-family: var(--yc-font-mono, ui-monospace, SFMono-Regular, Menlo, monospace);
  font-size: 12px;
  color: var(--yc-ink-2);
  letter-spacing: -0.2px;
}

/* 时间列不折行：130 宽时「2026-12-14 18:52」会断成两行，横向滚到边界就只剩两列孤零零的数字 */
.col-time {
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

/* 8 列在窄窗口必然横滑，右缘给一道渐隐——被裁掉的列是「还有内容」而不是「字被切坏」 */
.table-wrap {
  position: relative;
}

.table-wrap::after {
  content: '';
  position: absolute;
  top: 0;
  right: 0;
  bottom: 0;
  width: 18px;
  background: linear-gradient(90deg, rgba(255, 255, 255, 0.2), rgba(255, 255, 255, 0.96) 60%);
  pointer-events: none;
  z-index: 2;
}
</style>