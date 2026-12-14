<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { APP_META } from '../content/about'
import { requestDeleteCode, deleteAccount } from '../api/user'
import { useDeleteAccount } from '../composables/useDeleteAccount'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const auth = useAuthStore()
const deleted = ref(false)

const deletion = useDeleteAccount({
  requestCode: () => auth.withAuth((token) => requestDeleteCode(token)),
  submit: (code, confirm) => auth.withAuth((token) => deleteAccount(token, code, confirm)),
  onDeleted: async () => {
    deleted.value = true
    // 账号已注销，后端 logout 必然 401，本地清空即可
    await auth.logout()
  }
})

const {
  visible: delVisible,
  agreed: delAgreed,
  code: delCode,
  sending: delSending,
  submitting: delSubmitting,
  error: delError,
  tip: delTip,
  canSubmit: delCanSubmit,
  open: openDelete,
  cancel: cancelDelete,
  toggleAgree: toggleDelAgree,
  sendCode: sendDeleteCode,
  submit: submitDelete
} = deletion

function back() {
  if (window.history.length > 1) router.back()
  else void router.push('/me')
}

function copyEmail() {
  void navigator.clipboard?.writeText(APP_META.supportEmail)
}
</script>

<template>
  <main class="about">
    <header class="bar">
      <button class="icon" aria-label="返回" @click="back">
        <svg viewBox="0 0 24 24"><path d="M15 5 8 12l7 7" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      </button>
      <h1>关于</h1>
    </header>

    <section class="hero">
      <div class="mark">易宸</div>
      <p class="name">{{ APP_META.name }}</p>
      <p class="version">版本 {{ APP_META.version }} · {{ APP_META.buildLabel }}</p>
    </section>

    <section class="card">
      <div class="row">
        <span>运营主体</span>
        <span class="value">{{ APP_META.operator }}</span>
      </div>
      <button class="row" @click="router.push('/policy/terms')">
        <span>用户协议</span>
        <span class="arrow">›</span>
      </button>
      <button class="row" @click="router.push('/policy/privacy')">
        <span>隐私政策</span>
        <span class="arrow">›</span>
      </button>
      <div class="row">
        <span>客服邮箱</span>
        <button class="value link" @click="copyEmail">{{ APP_META.supportEmail }}</button>
      </div>
    </section>

    <section class="card">
      <h2>内容举报</h2>
      <p>
        如认为站内剧集、封面或文字侵犯你的合法权益，或存在违法违规内容，请发送邮件至
        {{ APP_META.supportEmail }}，注明剧名、集数与具体问题。我们会在收到后 3 个工作日内核查处理。
      </p>
    </section>

    <section class="card">
      <h2>未成年人保护</h2>
      <p>
        本应用内容面向成年人。未满 18 周岁的用户应在监护人同意与指导下使用，充值消费需经监护人确认。
        如需申请注销账号或删除个人信息，请通过上方客服邮箱联系我们，核验身份后处理。
      </p>
    </section>

    <p v-if="APP_META.icp" class="icp">{{ APP_META.icp }}</p>
    <p class="copy">{{ APP_META.copyright }}</p>

    <section v-if="auth.loggedIn" class="danger">
      <button class="danger-btn" @click="openDelete">注销账号</button>
      <p class="danger-tip">注销后账号无法恢复，请谨慎操作</p>
    </section>

    <section v-else-if="deleted" class="done">
      <p class="done-title">账号已注销</p>
      <p class="done-sub">感谢使用易宸短剧，数据已按隐私政策处理</p>
      <button class="btn btn-primary done-btn" @click="router.replace('/')">返回首页</button>
    </section>

    <div v-if="delVisible" class="mask" @click.self="cancelDelete">
      <div class="sheet" role="dialog" aria-label="注销账号">
        <div class="bar-handle"></div>
        <h2 class="sheet-title">注销账号</h2>

        <ul class="effects">
          <li>观看记录、追剧列表会被删除</li>
          <li>账号内金币（含充值所得）将全部作废，不予退还</li>
          <li>已解锁的剧集记录与充值订单会作为交易凭证保留</li>
          <li>手机号会被释放，可重新注册新账号</li>
          <li>注销后无法恢复，请确认后再操作</li>
        </ul>

        <button class="agree-row" @click="toggleDelAgree">
          <span class="check" :class="{ on: delAgreed }">
            <svg v-if="delAgreed" viewBox="0 0 24 24"><path d="M5 12.5 10 17l9-9" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" /></svg>
          </span>
          <span>我已了解上述后果</span>
        </button>

        <div class="code-row">
          <input
            v-model="delCode"
            inputmode="numeric"
            maxlength="6"
            placeholder="短信验证码"
            aria-label="短信验证码"
          />
          <button class="code-btn" :disabled="delSending || delSubmitting" @click="sendDeleteCode">
            {{ delSending ? '发送中' : '获取验证码' }}
          </button>
        </div>

        <p v-if="delError" class="del-error">{{ delError }}</p>
        <p v-else-if="delTip" class="del-tip">{{ delTip }}</p>

        <div class="sheet-actions">
          <button class="btn btn-ghost" :disabled="delSubmitting" @click="cancelDelete">再想想</button>
          <button class="btn danger-solid" :disabled="!delCanSubmit" @click="submitDelete">
            {{ delSubmitting ? '注销中…' : '确认注销' }}
          </button>
        </div>
      </div>
    </div>
  </main>
</template>

<style scoped>
.about {
  min-height: 100vh;
  padding: 14px 16px 40px;
  background: var(--bg);
}

.bar {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0 12px;
}

.icon {
  width: 34px;
  height: 34px;
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid var(--line);
  color: var(--text);
}

.icon svg {
  width: 18px;
  height: 18px;
}

h1 {
  font-size: 17px;
  font-weight: 700;
}

.hero {
  padding: 22px 0 24px;
  text-align: center;
}

.mark {
  display: inline-block;
  padding: 6px 14px;
  border-radius: 999px;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 3px;
  color: #fff;
  background: linear-gradient(135deg, #ff3b5c, #e11d4a);
  box-shadow: 0 8px 22px rgba(255, 45, 85, 0.28);
}

.name {
  margin-top: 12px;
  font-size: 17px;
  font-weight: 700;
}

.version {
  margin-top: 4px;
  font-size: 11px;
  color: var(--muted);
}

.card {
  margin-bottom: 12px;
  padding: 4px 14px;
  border-radius: var(--radius-m);
  background: var(--surface);
  border: 1px solid var(--line);
}

.card h2 {
  padding: 12px 0 0;
  font-size: 13px;
  font-weight: 700;
}

.card p {
  padding: 8px 0 12px;
  font-size: 12px;
  line-height: 1.85;
  color: var(--text-2);
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
  padding: 14px 0;
  font-size: 13px;
  color: var(--text);
  text-align: left;
  border-bottom: 1px solid var(--line);
}

.card .row:last-child {
  border-bottom: none;
}

.value {
  font-size: 12px;
  color: var(--muted);
  text-align: right;
}

.link {
  color: var(--accent);
}

.arrow {
  font-size: 16px;
  color: var(--muted);
}

.icp,
.copy {
  margin-top: 18px;
  text-align: center;
  font-size: 10px;
  color: #44444c;
  letter-spacing: 0.4px;
}

.danger {
  margin-top: 26px;
  padding-top: 18px;
  border-top: 1px solid var(--line);
  text-align: center;
}

.danger-btn {
  width: 100%;
  height: 46px;
  border-radius: var(--radius-m);
  font-size: 14px;
  font-weight: 600;
  color: var(--danger);
  background: rgba(255, 45, 85, 0.08);
  border: 1px solid rgba(255, 45, 85, 0.3);
}

.danger-tip {
  margin-top: 8px;
  font-size: 11px;
  color: #5f5f68;
}

.done {
  margin-top: 26px;
  padding: 22px 18px;
  border-radius: var(--radius-l);
  background: var(--surface);
  border: 1px solid var(--line);
  text-align: center;
}

.done-title {
  font-size: 15px;
  font-weight: 700;
}

.done-sub {
  margin-top: 6px;
  font-size: 12px;
  color: var(--muted);
}

.done-btn {
  width: 100%;
  height: 44px;
  margin-top: 16px;
}

.mask {
  position: fixed;
  inset: 0;
  z-index: 90;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgba(4, 4, 6, 0.78);
  backdrop-filter: blur(8px);
}

.sheet {
  width: 100%;
  max-width: 480px;
  padding: 10px 20px calc(20px + var(--safe-bottom));
  border-radius: 20px 20px 0 0;
  background: linear-gradient(180deg, #17171c, #0d0d10);
  border-top: 1px solid var(--line-strong);
}

.bar-handle {
  width: 36px;
  height: 4px;
  margin: 0 auto 14px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.18);
}

.sheet-title {
  font-size: 17px;
  font-weight: 700;
}

.effects {
  margin: 12px 0 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.9;
  color: var(--text-2);
}

.agree-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 14px;
  font-size: 12px;
  color: var(--text-2);
  text-align: left;
}

.check {
  width: 18px;
  height: 18px;
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: 1.5px solid var(--line-strong);
  color: #fff;
}

.check.on {
  background: var(--accent);
  border-color: var(--accent);
}

.check svg {
  width: 12px;
  height: 12px;
}

.code-row {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 46px;
  margin-top: 12px;
  padding: 0 14px;
  border-radius: var(--radius-m);
  background: var(--surface);
  border: 1px solid var(--line);
}

.code-row input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: none;
  outline: none;
  background: none;
  color: var(--text);
  font-size: 15px;
  letter-spacing: 1px;
}

.code-btn {
  flex: 0 0 auto;
  font-size: 12px;
  font-weight: 600;
  color: var(--accent);
}

.code-btn:disabled {
  color: var(--muted);
}

.del-error {
  margin-top: 8px;
  font-size: 12px;
  color: #ff7a90;
}

.del-tip {
  margin-top: 8px;
  font-size: 12px;
  color: #4ade80;
}

.sheet-actions {
  display: flex;
  gap: 10px;
  margin-top: 16px;
}

.sheet-actions .btn {
  flex: 1;
  height: 46px;
}

.danger-solid {
  color: #fff;
  background: linear-gradient(135deg, #ff3b5c, #c4143c);
}

.danger-solid:disabled {
  opacity: 0.45;
}
</style>