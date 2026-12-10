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
      // local profile 会把码回传，省得去翻后端日志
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

onBeforeUnmount(() => window.clearInterval(timer))
</script>

<template>
  <main class="login">
    <button class="back" @click="router.back()">← 返回</button>

    <h1>登录易宸短剧</h1>
    <p class="sub">未注册的手机号将自动注册</p>

    <label class="field">
      <span>手机号</span>
      <input v-model="phone" inputmode="numeric" maxlength="11" placeholder="请输入 11 位手机号" />
    </label>

    <label class="field">
      <span>验证码</span>
      <div class="row">
        <input v-model="code" inputmode="numeric" maxlength="6" placeholder="6 位数字" />
        <button class="code" :disabled="sending || countdown > 0" @click="requestCode">
          {{ countdown > 0 ? `${countdown}s` : '获取验证码' }}
        </button>
      </div>
    </label>

    <p v-if="tip" class="tip">{{ tip }}</p>
    <p v-if="error" class="error">{{ error }}</p>

    <button class="submit" :disabled="!canSubmit" @click="submit">
      {{ submitting ? '登录中…' : '登录' }}
    </button>
  </main>
</template>

<style scoped>
.login {
  min-height: 100vh;
  padding: 20px 20px 40px;
  box-sizing: border-box;
}

.back {
  border: none;
  background: none;
  color: #8a8a92;
  font-size: 14px;
  padding: 0;
}

h1 {
  margin: 28px 0 6px;
  font-size: 22px;
}

.sub {
  margin: 0 0 26px;
  color: #8a8a92;
  font-size: 12px;
}

.field {
  display: block;
  margin-bottom: 16px;
}

.field span {
  display: block;
  margin-bottom: 6px;
  color: #8a8a92;
  font-size: 12px;
}

input {
  width: 100%;
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid #2e2e34;
  background: #17171b;
  color: #f5f5f7;
  font-size: 15px;
  box-sizing: border-box;
  outline: none;
}

input:focus {
  border-color: #ff5f6d;
}

.row {
  display: flex;
  gap: 10px;
}

.row input {
  flex: 1;
}

.code {
  flex: none;
  padding: 0 14px;
  border-radius: 10px;
  border: 1px solid #2e2e34;
  background: transparent;
  color: #ff8a93;
  font-size: 13px;
}

.code:disabled {
  color: #4a4a55;
}

.tip {
  margin: 0 0 12px;
  color: #6ea8fe;
  font-size: 12px;
}

.error {
  margin: 0 0 12px;
  color: #ff5f6d;
  font-size: 13px;
}

.submit {
  width: 100%;
  margin-top: 8px;
  padding: 13px;
  border-radius: 10px;
  border: none;
  background: #ff5f6d;
  color: #fff;
  font-size: 15px;
}

.submit:disabled {
  background: #3a2a2c;
  color: #8a8a92;
}
</style>