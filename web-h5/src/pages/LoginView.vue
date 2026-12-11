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
        <div class="input-wrap">
          <span class="prefix">+86</span>
          <input
            v-model="phone"
            inputmode="numeric"
            maxlength="11"
            placeholder="请输入手机号"
            autocomplete="tel"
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
          <button class="code-btn" :disabled="countdown > 0 || sending" @click.prevent="requestCode">
            {{ countdown > 0 ? `${countdown}s 后重发` : sending ? '发送中' : '获取验证码' }}
          </button>
        </div>
      </label>

      <div class="agree" :class="{ warn: agreeWarn }">
        <button
          class="check"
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

      <p v-if="error" class="error">{{ error }}</p>
      <p v-else-if="tip" class="tip">{{ tip }}</p>

      <button class="btn btn-primary submit" :disabled="!canSubmit" @click="submit">
        {{ submitting ? '登录中…' : '登录 / 注册' }}
      </button>
    </section>
  </main>
</template>

<style scoped>
.login {
  min-height: 100vh;
  padding: 18px 22px 40px;
  background:
    radial-gradient(circle at 20% 0%, rgba(255, 45, 85, 0.22), transparent 46%),
    radial-gradient(circle at 90% 18%, rgba(90, 110, 255, 0.16), transparent 42%),
    var(--bg);
}

.icon {
  width: 34px;
  height: 34px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  border: 1px solid var(--line);
}

.icon svg {
  width: 18px;
  height: 18px;
}

.brand {
  margin-top: 44px;
}

.mark {
  display: inline-block;
  padding: 5px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 2px;
  color: #fff;
  background: linear-gradient(135deg, #ff3b5c, #e11d4a);
  box-shadow: 0 8px 22px rgba(255, 45, 85, 0.32);
}

.brand h1 {
  margin-top: 18px;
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
  margin-top: 40px;
  display: flex;
  flex-direction: column;
  gap: 16px;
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
  padding: 0 16px;
  border-radius: var(--radius-m);
  background: var(--surface);
  border: 1px solid var(--line);
  transition: border-color 0.18s ease;
}

.input-wrap:focus-within {
  border-color: rgba(255, 45, 85, 0.55);
  background: var(--surface-2);
}

.prefix {
  font-size: 14px;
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
  color: #5c5c66;
  font-size: 14px;
  letter-spacing: 0;
}

.code-btn {
  flex: 0 0 auto;
  font-size: 13px;
  font-weight: 600;
  color: var(--accent);
}

.code-btn:disabled {
  color: var(--muted);
}

.error {
  font-size: 12px;
  color: #ff7a90;
}

.tip {
  font-size: 12px;
  color: #4ade80;
}

.submit {
  width: 100%;
  height: 50px;
  margin-top: 6px;
  font-size: 16px;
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
}

.check svg {
  width: 12px;
  height: 12px;
}

.agree.warn .check {
  border-color: #ff7a90;
  box-shadow: 0 0 0 3px rgba(255, 45, 85, 0.16);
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