<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '../api/http'
import { createOrder, fetchAccount, fetchFlows, fetchPackages, mockPay } from '../api/wallet'
import type { CoinFlow, WalletAccount } from '../api/types'
import { useRecharge } from '../composables/useRecharge'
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
const toast = ref('')

const {
  open: rechargeOpen,
  loading: rechargeLoading,
  paying: rechargePaying,
  hint: rechargeHint,
  packages: rechargePackages,
  selectedId: rechargeSelectedId,
  selected: rechargeSelected,
  openSheet,
  closeSheet: closeRecharge,
  select: selectPackage,
  pay: payRecharge
} = useRecharge({
  loadPackages: () => fetchPackages(),
  createOrder: (packageId) => auth.withAuth((token) => createOrder(token, packageId)),
  payOrder: (orderNo) => auth.withAuth((token) => mockPay(token, orderNo)),
  onPaid: (order) => {
    toast.value = `充值成功 +${order.coins} 金币`
    window.setTimeout(() => (toast.value = ''), 2400)
    void load()
  },
  onLogin: goLogin
})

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
      <button class="back" aria-label="返回" @click="router.back()">
        <svg viewBox="0 0 24 24">
          <path
            d="M15 5 8 12l7 7"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
        </svg>
      </button>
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
        <button class="recharge tap" @click="openSheet">充值</button>
      </div>
      <p class="rule">金币用于解锁剧集，解锁后永久有效；金币不可提现、不可转让。</p>
    </section>

    <section v-else class="guest">
      <div class="guest-icon">
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="12" r="8.2" fill="none" stroke="currentColor" stroke-width="1.7" />
          <path
            d="M8.9 8 12 11.7 15.1 8M12 11.7v4.6M9.4 12.8h5.2M9.4 15h5.2"
            fill="none"
            stroke="currentColor"
            stroke-width="1.4"
            stroke-linecap="round"
          />
        </svg>
      </div>
      <p class="guest-title">登录后查看金币</p>
      <p class="guest-sub">新人登录即送 60 金币，够解锁两集</p>
      <button class="btn btn-primary" @click="goLogin">手机号登录</button>
    </section>

    <!-- 未登录时下面是一整屏黑，用三行把金币的规则讲清楚 -->
    <ul v-if="!auth.loggedIn" class="perks">
      <li>
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M12 4.6l7 3.2v4.4c0 4-3 6.6-7 7.8-4-1.2-7-3.8-7-7.8V7.8z" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round" />
          <path d="M9.2 12.4l2 2 3.6-3.9" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <span><b>解锁付费集</b>免费集直接看，付费集一次解锁永久可看</span>
      </li>
      <li>
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <circle cx="12" cy="12" r="8" fill="none" stroke="currentColor" stroke-width="1.5" />
          <path d="M12 7.8v8.4M9.7 10.3h3.6a1.4 1.4 0 0 1 0 2.8h-2.6a1.4 1.4 0 0 0 0 2.8h3.2" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" />
        </svg>
        <span><b>新人 60 金币</b>登录即到账，够解锁两集</span>
      </li>
      <li>
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M5 19V6.4M5 19h14" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" />
          <path d="M8.6 15.2l3.2-3.6 2.6 2 3-3.8" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round" />
        </svg>
        <span><b>每笔都记得</b>解锁了哪一集、花了多少，明细里都能查</span>
      </li>
    </ul>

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
        <button v-if="hasMore" class="more tap" :disabled="loadingMore" @click="loadMore">
          {{ loadingMore ? '加载中…' : '加载更多' }}
        </button>
      </div>

      <div v-else class="state empty">
        <p>还没有金币记录</p>
        <button class="btn btn-ghost" @click="router.push('/')">去看剧</button>
      </div>
    </template>

    <Transition name="toast">
      <p v-if="toast" class="toast">{{ toast }}</p>
    </Transition>

    <Transition name="sheet">
      <div v-if="rechargeOpen" class="sheet-mask" @click.self="closeRecharge">
        <section class="sheet" role="dialog" aria-label="充值">
          <header class="sheet-head">
            <h2>充值金币</h2>
            <button class="sheet-close" aria-label="关闭" @click="closeRecharge">
              <svg viewBox="0 0 24 24">
                <path
                  d="M6.4 6.4l11.2 11.2M17.6 6.4L6.4 17.6"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                />
              </svg>
            </button>
          </header>
          <p class="sheet-sub">1 元 = 100 金币，一集 30 金币约 0.3 元</p>

          <div v-if="rechargeLoading" class="pkg-list">
            <div v-for="i in 3" :key="i" class="skeleton pkg-skeleton"></div>
          </div>

          <div v-else-if="rechargePackages.length" class="pkg-list">
            <button
              v-for="item in rechargePackages"
              :key="item.id"
              class="pkg tap"
              :class="{ active: rechargeSelectedId === item.id }"
              :disabled="rechargePaying"
              @click="selectPackage(item.id)"
            >
              <span class="pkg-coins">{{ item.coins }}<em>金币</em></span>
              <span class="pkg-price">¥{{ (item.amountCents / 100).toFixed(0) }}</span>
              <span v-if="rechargeSelectedId === item.id" class="pkg-check">
                <svg viewBox="0 0 24 24" aria-hidden="true">
                  <path
                    d="M4.8 12.6l4.8 4.8L19.2 6.8"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2.4"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                </svg>
              </span>
            </button>
          </div>

          <p v-else class="sheet-empty">暂时没有可购买的套餐</p>

          <p v-if="rechargeHint" class="sheet-hint">{{ rechargeHint }}</p>

          <button
            class="btn btn-primary pay"
            :disabled="rechargePaying || !rechargeSelected"
            @click="payRecharge"
          >
            {{
              rechargePaying
                ? '支付中…'
                : rechargeSelected
                  ? `支付 ¥${(rechargeSelected.amountCents / 100).toFixed(0)}`
                  : '选择套餐'
            }}
          </button>
          <p class="sheet-rule">充值后金币立即到账，不可提现、不可转让；支付即视为同意金币规则。</p>
        </section>
      </div>
    </Transition>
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
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  color: var(--text);
  background: var(--surface-glass);
  border: 1px solid var(--line);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
}

.back svg {
  width: 18px;
  height: 18px;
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
  border: 1px solid var(--gold-line);
  background:
    radial-gradient(130% 95% at 100% 0%, var(--gold-soft), transparent 56%),
    linear-gradient(160deg, var(--surface-3), var(--surface) 62%);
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
  border-radius: var(--radius-pill);
  font-size: 13px;
  font-weight: 700;
  color: var(--gold-ink);
  background: var(--gold-grad);
  box-shadow: 0 8px 18px rgba(255, 192, 70, 0.24);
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

.toast {
  position: fixed;
  left: 50%;
  bottom: calc(84px + var(--safe-bottom));
  transform: translateX(-50%);
  padding: 9px 18px;
  border-radius: var(--radius-pill);
  font-size: 13px;
  font-weight: 700;
  color: var(--gold-ink);
  background: var(--gold-grad);
  box-shadow: 0 10px 24px rgba(0, 0, 0, 0.4);
  z-index: 30;
}

.toast-enter-active,
.toast-leave-active {
  transition: opacity 0.2s, transform 0.2s;
}

.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translate(-50%, 8px);
}

.sheet-mask {
  position: fixed;
  inset: 0;
  z-index: 40;
  display: flex;
  align-items: flex-end;
  background: var(--overlay);
  backdrop-filter: blur(2px);
}

.sheet {
  width: 100%;
  max-width: 480px;
  margin: 0 auto;
  padding: 18px 16px calc(18px + var(--safe-bottom));
  border-radius: var(--radius-l) var(--radius-l) 0 0;
  background: var(--surface);
  border-top: 1px solid var(--line);
}

.sheet-enter-active,
.sheet-leave-active {
  transition: opacity 0.22s;
}

.sheet-enter-active .sheet,
.sheet-leave-active .sheet {
  transition: transform 0.22s ease;
}

.sheet-enter-from,
.sheet-leave-to {
  opacity: 0;
}

.sheet-enter-from .sheet,
.sheet-leave-to .sheet {
  transform: translateY(100%);
}

.sheet-head {
  display: flex;
  align-items: center;
}

.sheet-head h2 {
  flex: 1;
  font-size: 16px;
  font-weight: 700;
}

.sheet-close {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  color: var(--text-2);
  background: var(--surface-glass);
  border: 1px solid var(--line);
}

.sheet-close svg {
  width: 14px;
  height: 14px;
}

.sheet-sub {
  margin-top: 6px;
  font-size: 11px;
  color: var(--muted);
}

.pkg-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 14px;
}

.pkg {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 14px 14px;
  border-radius: var(--radius-m);
  border: 1px solid var(--line);
  background: var(--surface-2);
  text-align: left;
}

.pkg.active {
  border-color: var(--gold);
  background: var(--gold-soft);
}

.pkg-coins {
  flex: 1;
  font-size: 18px;
  font-weight: 800;
  color: var(--gold);
  font-variant-numeric: tabular-nums;
}

.pkg-coins em {
  margin-left: 4px;
  font-size: 11px;
  font-style: normal;
  font-weight: 500;
  color: var(--text-2);
}

.pkg-price {
  font-size: 14px;
  font-weight: 600;
  color: var(--text);
}

.pkg-check {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  color: var(--gold-ink);
  background: var(--gold);
}

.pkg-check svg {
  width: 12px;
  height: 12px;
}

.pkg-skeleton {
  height: 54px;
  border-radius: var(--radius-m);
}

.sheet-empty {
  padding: 22px 0;
  font-size: 13px;
  color: var(--muted);
  text-align: center;
}

.sheet-hint {
  margin-top: 12px;
  font-size: 12px;
  color: var(--danger);
}

.pay {
  width: 100%;
  margin-top: 16px;
}

.pay:disabled {
  opacity: 0.5;
}

.sheet-rule {
  margin-top: 10px;
  font-size: 10px;
  line-height: 1.6;
  color: var(--muted);
  text-align: center;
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

.perks {
  margin-top: 14px;
  padding: 4px 2px;
  list-style: none;
  border-radius: var(--radius-l);
  background: var(--surface-glass);
  box-shadow: inset 0 0 0 1px var(--line);
}

.perks li {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  font-size: 12.5px;
  line-height: 1.5;
  color: var(--text-2);
}

.perks li + li {
  border-top: 1px solid var(--line-soft);
}

.perks svg {
  flex: 0 0 auto;
  width: 18px;
  height: 18px;
  color: var(--accent);
}

.perks b {
  margin-right: 6px;
  font-weight: 600;
  color: var(--text);
}

.guest-icon {
  width: 34px;
  height: 34px;
  margin-bottom: 2px;
  color: var(--gold);
}

.guest-icon svg {
  width: 100%;
  height: 100%;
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

.skeleton.line {
  height: 13px;
  border-radius: var(--radius-xs);
}
</style>