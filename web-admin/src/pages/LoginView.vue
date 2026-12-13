<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAdminAuthStore } from '../stores/adminAuth'

const route = useRoute()
const router = useRouter()
const auth = useAdminAuthStore()

const appVersion = __APP_VERSION__
const form = reactive({ username: 'admin', password: '' })
const loading = ref(false)

async function submit() {
  if (!form.username.trim() || !form.password) {
    ElMessage.warning('请输入用户名和密码')
    return
  }
  loading.value = true
  try {
    await auth.login(form.username.trim(), form.password)
    ElMessage.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/dramas'
    router.replace(redirect)
  } catch {
    // 错误提示由 http 拦截器统一弹出
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <div class="brand-mark">易</div>
      <h1>易宸短剧 · 运营后台</h1>
      <p class="tip">仅限内部运营使用</p>
      <el-form label-position="top" @submit.prevent>
        <el-form-item label="用户名">
          <el-input v-model="form.username" placeholder="请输入用户名" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="请输入密码"
            autocomplete="current-password"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-button type="primary" class="submit" :loading="loading" @click="submit">登录</el-button>
      </el-form>
      <p class="foot">v{{ appVersion }} · 仅内网访问</p>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(1200px 600px at 15% 0%, #212b3d 0%, transparent 60%),
    radial-gradient(900px 500px at 100% 100%, #1b2436 0%, transparent 55%), #111827;
}

.login-card {
  width: 380px;
  padding: 32px 32px 28px;
  background: var(--yc-surface);
  border-radius: var(--yc-radius);
  box-shadow: 0 24px 64px rgba(0, 0, 0, 0.38);
}

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  margin-bottom: 16px;
  border-radius: 9px;
  background: linear-gradient(135deg, #5b78ff, var(--yc-primary));
  color: #fff;
  font-size: 15px;
  font-weight: 600;
}

h1 {
  margin: 0 0 6px;
  font-size: 20px;
  color: var(--yc-ink);
}

.tip {
  margin: 0 0 22px;
  font-size: 13px;
  color: var(--yc-ink-3);
}

.submit {
  width: 100%;
  height: 38px;
  margin-top: 6px;
}

.foot {
  margin: 20px 0 0;
  font-size: 11px;
  color: var(--yc-ink-3);
  text-align: center;
  letter-spacing: 0.02em;
}
</style>