<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { sendSmsCode } from '../api/auth'
import { ApiError } from '../api/http'
import { useAuthStore } from '../stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const phone = ref('')
const code = ref('')
const sending = ref(false)
const submitting = ref(false)
const error = ref('')
const tip = ref('')
const countdown = ref(0)

let timer: number | undefined

const phoneValid = computed(() => /^1[3-9]\d{9}$/.test(phone.value.trim()))
// 失焦才判错：边输边红会让第一次输入的用户以为一直在出错
const phoneTouched = ref(false)
const phoneBad = computed(() => phoneTouched.value && phone.value.trim() !== '' && !phoneValid.value)

function blurPhone() {
  phoneTouched.value = true
}
const canSubmit = computed(() => phoneValid.value && code.value.trim().length >= 4 && !submitting.value)
const redirect = computed(() => (route.query.redirect as string) || '/')

// 必须由用户主动勾选，默认不勾——「登录即代表同意」在应用商店审核中判违规
const agreed = ref(false)
const agreeWarn = ref(false)

function toggleAgree() {
  agreed.value = !agreed.value
  if (agreed.value) agreeWarn.value = false
}

function startCountdown(seconds: number) {
  countdown.value = seconds
  window.clearInterval(timer)
  timer = window.setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0) window.clearInterval(timer)
  }, 1000)
}

function onPhoneInput() {
  if (!phoneBad.value) return
  phoneTouched.value = false
}

async function requestCode() {
  error.value = ''
  tip.value = ''
  if (!phoneValid.value) {
    error.value = '请输入正确的手机号'
    return
  }
  sending.value = true
  try {
    const result = await sendSmsCode(phone.value.trim())
    startCountdown(60)
    if (result.debugCode) {
      code.value = result.debugCode
      tip.value = '本地联调：验证码已自动填入'
    } else {
      tip.value = '验证码已发送，5 分钟内有效'
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '发送失败'
  } finally {
    sending.value = false
  }
}

async function submit() {
  if (!canSubmit.value) return
  error.value = ''
  if (!agreed.value) {
    agreeWarn.value = true
    error.value = '请先勾选「我已阅读并同意」后再登录'
    return
  }
  submitting.value = true
  try {
    await auth.login(phone.value.trim(), code.value.trim())
    await router.replace(redirect.value)
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : '登录失败'
  } finally {
    submitting.value = false
  }
}

function back() {
  if (window.history.length > 1) router.back()
  else void router.push('/')
}

onBeforeUnmount(() => window.clearInterval(timer))
</script>

<template>
  <main class="login">
    <button class="icon" aria-label="返回" @click="back">
      <svg viewBox="0 0 24 24"><path d="M15 5 8 12l7 7" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
    </button>

    <section class="brand">
      <div class="mark">易宸</div>
      <h1>看短剧，就上易宸</h1>
      <p>手机号登录，未注册将自动创建账号</p>
    </section>

    <section class="form">
      <label class="field">
        <span class="label">手机号</span>
        <div class="input-wrap" :class="{ bad: phoneBad }">
          <span class="prefix">+86</span>
          <input
            v-model="phone"
            inputmode="numeric"
            maxlength="11"
            placeholder="请输入手机号"
            autocomplete="tel"
            @blur="blurPhone"
            @input="onPhoneInput"
          />
        </div>
      </label>

      <label class="field">
        <span class="label">验证码</span>
        <div class="input-wrap">
          <input
            v-model="code"
            inputmode="numeric"
            maxlength="6"
            placeholder="6 位数字验证码"
            autocomplete="one-time-code"
          />
          <button class="code-btn tap" :disabled="countdown > 0 || sending" @click.prevent="requestCode">
            {{ countdown > 0 ? `${countdown}s 后重发` : sending ? '发送中' : '获取验证码' }}
          </button>
        </div>
      </label>

      <div class="agree" :class="{ warn: agreeWarn }">
        <button
          class="check tap"
          :class="{ on: agreed }"
          role="checkbox"
          :aria-checked="agreed"
          aria-label="同意用户协议与隐私政策"
          @click="toggleAgree"
        >
          <svg v-if="agreed" viewBox="0 0 24 24"><path d="M5 12.5 10 17l9-9" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" /></svg>
        </button>
        <p class="agree-text">
          <span @click="toggleAgree">我已阅读并同意</span>
          <router-link to="/policy/terms">《用户协议》</router-link>
          与
          <router-link to="/policy/privacy">《隐私政策》</router-link>
        </p>
      </div>

      <p
        class="hint-line"
        :class="error || phoneBad ? 'is-error' : tip ? 'is-tip' : ''"
        aria-live="polite"
      >
        {{ error || (phoneBad ? '手机号格式不对，需要 11 位数字' : tip) || '' }}
      </p>

      <button class="btn btn-primary submit" :disabled="!canSubmit" @click="submit">
        {{ submitting ? '登录中…' : '登录 / 注册' }}
      </button>
    </section>
  </main>
</template>

<style scoped>
.login {
  position: relative;
  min-height: 100vh;
  padding: 14px 16px calc(40px + var(--safe-bottom));
}

/* 品牌页额外的一束光：压在 --bg-grad 之上，只用 --accent-soft，不再自己配色 */
.login::before {
  content: "";
  position: absolute;
  inset: 0 0 auto;
  height: 320px;
  pointer-events: none;
  background: radial-gradient(70% 100% at 30% 0%, var(--accent-soft), transparent 70%);
}

.icon {
  position: absolute;
  top: 14px;
  left: 14px;
  z-index: 2;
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

.icon svg {
  width: 18px;
  height: 18px;
}

.brand {
  position: relative;
  margin-top: 54px;
}

.mark {
  display: inline-block;
  padding: 5px 12px;
  border-radius: var(--radius-pill);
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 2px;
  color: #fff;
  background: var(--accent-grad);
  box-shadow: 0 8px 22px var(--accent-soft);
}

.brand h1 {
  margin-top: 16px;
  font-size: 27px;
  font-weight: 800;
  letter-spacing: 0.5px;
  line-height: 1.28;
}

.brand p {
  margin-top: 8px;
  font-size: 13px;
  color: var(--muted);
}

.form {
  position: relative;
  margin-top: 32px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.field {
  display: block;
}

.label {
  display: block;
  margin-bottom: 8px;
  font-size: 12px;
  color: var(--muted);
  letter-spacing: 0.3px;
}

.input-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 52px;
  padding: 0 14px;
  border-radius: var(--radius-m);
  background: var(--surface-2);
  border: 1px solid var(--line);
  transition:
    border-color var(--dur) var(--ease-out),
    background var(--dur) var(--ease-out),
    box-shadow var(--dur) var(--ease-out);
}

.input-wrap:focus-within {
  border-color: var(--accent);
  background: var(--surface-3);
  box-shadow: 0 0 0 3px var(--accent-soft);
}

/* 错误态靠「淡红底 + 红描边」区分于焦点态（焦点是亮描边 + 外环）：
   --danger 与 --accent 同为红系，只换描边颜色用户分不出来 */
.input-wrap.bad,
.input-wrap.bad:focus-within {
  border-color: var(--danger);
  background: var(--danger-soft);
  box-shadow: none;
}

.input-wrap.bad .prefix {
  color: var(--danger);
  border-right-color: var(--danger-soft);
}

.prefix {
  font-size: 13px;
  color: var(--text-2);
  padding-right: 10px;
  border-right: 1px solid var(--line);
}

.input-wrap input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: none;
  outline: none;
  background: none;
  color: var(--text);
  font-size: 16px;
  letter-spacing: 0.5px;
}

.input-wrap input::placeholder {
  color: var(--ink-ghost);
  font-size: 14px;
  letter-spacing: 0;
}

.code-btn {
  flex: 0 0 auto;
  height: 32px;
  padding: 0 10px;
  border-radius: var(--radius-pill);
  font-size: 12px;
  font-weight: 600;
  color: var(--accent);
  background: var(--accent-soft);
  border: 1px solid transparent;
  white-space: nowrap;
}

.code-btn:disabled {
  color: var(--muted);
  background: transparent;
  border-color: var(--line);
}

.hint-line {
  min-height: 17px;
  margin-top: -4px;
  font-size: 12px;
  line-height: 17px;
  color: transparent;
}

.hint-line.is-error {
  color: var(--danger);
}

.hint-line.is-tip {
  color: var(--success);
}

.submit {
  width: 100%;
  height: 50px;
  margin-top: 2px;
  font-size: 16px;
}

/* 禁用态不用半透明红：那会让主按钮看起来「坏了」 */
.submit:disabled {
  color: var(--muted);
  background: var(--surface-2);
  box-shadow: none;
  opacity: 1;
}

.agree {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin-top: 6px;
}

.check {
  flex: 0 0 auto;
  width: 18px;
  height: 18px;
  margin-top: 1px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  border: 1.5px solid var(--line-strong);
  background: transparent;
  color: #fff;
  transition: background 0.16s ease, border-color 0.16s ease;
}

.check.on {
  background: var(--accent);
  border-color: var(--accent);
  box-shadow: 0 2px 8px var(--accent-soft);
}

.check svg {
  width: 12px;
  height: 12px;
}

.agree.warn .check {
  border-color: var(--danger);
  box-shadow: 0 0 0 3px var(--danger-soft);
}

.agree-text {
  flex: 1;
  font-size: 11px;
  line-height: 1.6;
  color: var(--muted);
}

.agree-text a {
  color: var(--accent);
  text-decoration: none;
}
</style>