<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '../api/http'
import { fetchAccount, fetchFlows } from '../api/wallet'
import type { CoinFlow, WalletAccount } from '../api/types'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const auth = useAuthStore()

const account = ref<WalletAccount | null>(null)
const flows = ref<CoinFlow[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(true)
const loadingMore = ref(false)
const error = ref('')
const rechargeHint = ref('')

const hasMore = computed(() => flows.value.length < total.value)

const bizLabel: Record<string, string> = {
  REGISTER_GIFT: '新人见面礼',
  EPISODE_UNLOCK: '解锁剧集',
  RECHARGE: '充值'
}

async function load() {
  if (!auth.loggedIn) {
    loading.value = false
    return
  }
  loading.value = true
  error.value = ''
  try {
    const [wallet, first] = await auth.withAuth((token) =>
      Promise.all([fetchAccount(token), fetchFlows(token, 1, size)])
    )
    account.value = wallet
    flows.value = first.list
    total.value = first.total
    page.value = 1
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '加载失败'
  } finally {
    loading.value = false
  }
}

async function loadMore() {
  if (loadingMore.value || !hasMore.value) return
  loadingMore.value = true
  try {
    const next = await auth.withAuth((token) => fetchFlows(token, page.value + 1, size))
    flows.value = [...flows.value, ...next.list]
    total.value = next.total
    page.value += 1
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '加载失败'
  } finally {
    loadingMore.value = false
  }
}

function goLogin() {
  void router.push({ path: '/login', query: { redirect: '/wallet' } })
}

function showRechargeHint() {
  rechargeHint.value = '充值将在支付接入后开放，先用新人赠币看剧'
  window.setTimeout(() => (rechargeHint.value = ''), 2400)
}

function timeText(ts: number) {
  const d = new Date(ts)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

function amountText(amount: number) {
  return amount > 0 ? `+${amount}` : String(amount)
}

function labelOf(flow: CoinFlow) {
  return flow.remark || bizLabel[flow.bizType] || '金币变动'
}

onMounted(load)
</script>

<template>
  <main class="wallet">
    <header class="top">
      <button class="back" aria-label="返回" @click="router.back()">‹</button>
      <h1>我的金币</h1>
      <span class="spacer"></span>
    </header>

    <section v-if="auth.loggedIn" class="balance-card">
      <p class="balance-label">金币余额</p>
      <p class="balance-value">
        {{ account ? account.balance : '—' }}
        <span>金币</span>
      </p>
      <div class="stats">
        <div>
          <p class="stat-num">{{ account ? account.totalEarned : '—' }}</p>
          <p class="stat-label">累计获得</p>
        </div>
        <div>
          <p class="stat-num">{{ account ? account.totalSpent : '—' }}</p>
          <p class="stat-label">累计消耗</p>
        </div>
        <button class="recharge" @click="showRechargeHint">充值</button>
      </div>
      <p class="rule">金币用于解锁剧集，解锁后永久有效；金币不可提现、不可转让。</p>
      <p v-if="rechargeHint" class="recharge-hint">{{ rechargeHint }}</p>
    </section>

    <section v-else class="guest">
      <div class="guest-icon">🪙</div>
      <p class="guest-title">登录后查看金币</p>
      <p class="guest-sub">新人登录即送 60 金币，够解锁两集</p>
      <button class="btn btn-primary" @click="goLogin">手机号登录</button>
    </section>

    <template v-if="auth.loggedIn">
      <div class="section-head">
        <h2>金币明细</h2>
        <span v-if="total" class="count">{{ total }} 条</span>
      </div>

      <div v-if="loading" class="flows">
        <div v-for="i in 4" :key="i" class="flow">
          <div class="flow-main">
            <div class="skeleton line" style="width: 45%"></div>
            <div class="skeleton line" style="width: 28%; height: 10px"></div>
          </div>
          <div class="skeleton line" style="width: 42px"></div>
        </div>
      </div>

      <p v-else-if="error" class="state">
        {{ error }}
        <button class="retry" @click="load">重试</button>
      </p>

      <div v-else-if="flows.length" class="flows">
        <div v-for="flow in flows" :key="flow.id" class="flow">
          <div class="flow-main">
            <p class="flow-title">{{ labelOf(flow) }}</p>
            <p class="flow-time">{{ timeText(flow.createdAt) }} · 余额 {{ flow.balanceAfter }}</p>
          </div>
          <p class="flow-amount" :class="{ income: flow.amount > 0 }">{{ amountText(flow.amount) }}</p>
        </div>
        <button v-if="hasMore" class="more" :disabled="loadingMore" @click="loadMore">
          {{ loadingMore ? '加载中…' : '加载更多' }}
        </button>
      </div>

      <div v-else class="state empty">
        <p>还没有金币记录</p>
        <button class="btn btn-ghost" @click="router.push('/')">去看剧</button>
      </div>
    </template>
  </main>
</template>

<style scoped>
.wallet {
  min-height: 100vh;
  padding: 14px 16px calc(30px + var(--safe-bottom));
}

.top {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 0 16px;
}

.back {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  font-size: 22px;
  line-height: 1;
  color: var(--text);
  background: rgba(255, 255, 255, 0.08);
}

.top h1 {
  flex: 1;
  font-size: 17px;
  font-weight: 700;
  text-align: center;
}

.spacer {
  width: 34px;
}

.balance-card {
  padding: 20px 18px;
  border-radius: var(--radius-l);
  border: 1px solid rgba(255, 192, 70, 0.24);
  background:
    radial-gradient(120% 90% at 100% 0%, rgba(255, 192, 70, 0.22), transparent 60%),
    linear-gradient(160deg, #1e1a12, var(--surface));
}

.balance-label {
  font-size: 12px;
  color: var(--text-2);
}

.balance-value {
  margin-top: 6px;
  font-size: 40px;
  font-weight: 800;
  line-height: 1.1;
  color: var(--gold);
  font-variant-numeric: tabular-nums;
}

.balance-value span {
  margin-left: 6px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-2);
}

.stats {
  display: flex;
  align-items: center;
  gap: 26px;
  margin-top: 14px;
}

.stat-num {
  font-size: 15px;
  font-weight: 700;
}

.stat-label {
  margin-top: 2px;
  font-size: 11px;
  color: var(--muted);
}

.recharge {
  margin-left: auto;
  padding: 9px 20px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 600;
  color: #241a06;
  background: linear-gradient(135deg, #ffd479, var(--gold));
  box-shadow: 0 8px 18px rgba(255, 192, 70, 0.26);
}

.rule {
  margin-top: 14px;
  font-size: 11px;
  line-height: 1.6;
  color: var(--muted);
}

.recharge-hint {
  margin-top: 8px;
  font-size: 12px;
  color: var(--gold);
}

.guest {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  padding: 34px 20px;
  border-radius: var(--radius-l);
  background: var(--surface);
  border: 1px solid var(--line);
  text-align: center;
}

.guest-icon {
  font-size: 30px;
}

.guest-title {
  font-size: 16px;
  font-weight: 700;
}

.guest-sub {
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--muted);
}

.section-head {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 24px 2px 10px;
}

.section-head h2 {
  font-size: 15px;
  font-weight: 700;
}

.count {
  font-size: 11px;
  color: var(--muted);
}

.flows {
  border-radius: var(--radius-m);
  background: var(--surface);
  border: 1px solid var(--line);
  overflow: hidden;
}

.flow {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 14px;
}

.flow + .flow {
  border-top: 1px solid var(--line);
}

.flow-main {
  flex: 1;
  min-width: 0;
}

.flow-title {
  font-size: 14px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.flow-time {
  margin-top: 4px;
  font-size: 11px;
  color: var(--muted);
}

.flow-amount {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-2);
  font-variant-numeric: tabular-nums;
}

.flow-amount.income {
  color: var(--gold);
}

.more {
  width: 100%;
  padding: 13px 0;
  font-size: 12px;
  color: var(--text-2);
  border-top: 1px solid var(--line);
}

.state {
  padding: 26px 16px;
  border-radius: var(--radius-m);
  background: var(--surface);
  border: 1px solid var(--line);
  text-align: center;
  font-size: 13px;
  color: var(--text-2);
}

.state.empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
}

.retry {
  margin-left: 8px;
  font-size: 12px;
  color: var(--accent);
}

.skeleton {
  border-radius: 6px;
  background: linear-gradient(90deg, #1d1d23, #26262e, #1d1d23);
  background-size: 200% 100%;
  animation: shimmer 1.2s infinite;
}

.skeleton.line {
  height: 13px;
}

@keyframes shimmer {
  from {
    background-position: 200% 0;
  }
  to {
    background-position: -200% 0;
  }
}
</style>