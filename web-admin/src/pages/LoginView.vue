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
  <div class="login">
    <div class="grid" aria-hidden="true" />
    <div class="glow glow-a" aria-hidden="true" />
    <div class="glow glow-b" aria-hidden="true" />
    <div class="glow glow-b2" aria-hidden="true" />
    <div class="glow glow-c" aria-hidden="true" />
    <div class="glow glow-d" aria-hidden="true" />

    <header class="brand">
      <span class="brand-mark">易</span>
      <span class="brand-name">易宸短剧</span>
      <span class="brand-split" />
      <span class="brand-sub">运营后台</span>
    </header>

    <main class="stage">
      <section class="pitch">
        <p class="eyebrow">Operations Console</p>
        <h1>把每一部短剧的<br />运营数据看清楚</h1>
        <p class="lede">播放漏斗、付费转化、用户分群，不用在三个系统之间来回切。</p>
        <ul class="points">
          <li>播放、完播、解锁，按集拆开看</li>
          <li>充值漏斗五步，掉在哪儿一眼看到</li>
          <li>分群口径固定，数字对得上账</li>
        </ul>
      </section>

      <section class="card">
        <h2>登录</h2>
        <p class="card-sub">使用运营账号进入工作台</p>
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
          <el-button type="primary" class="submit" :loading="loading" @click="submit">
            进入后台
          </el-button>
        </el-form>
        <p class="foot">仅限内部运营使用 · 账号由超管分配</p>
      </section>
    </main>

    <footer class="page-foot">
      <span>v{{ appVersion }}</span>
      <span class="dot" />
      <span>仅内网访问</span>
      <span class="dot" />
      <span>© 2026 易宸短剧</span>
    </footer>
  </div>
</template>

<style scoped>
.login {
  position: relative;
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  overflow: hidden;
  background: linear-gradient(158deg, #0a0f1e 0%, #121a2e 48%, #0a101c 100%);
  color: #e7ecf6;
}

/* 极细网格：给玻璃一层可被折射的纹理，透明度低到只在大屏上隐约可见 */
.grid {
  position: absolute;
  inset: 0;
  background-image: linear-gradient(rgba(255, 255, 255, 0.035) 1px, transparent 1px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.035) 1px, transparent 1px);
  background-size: 56px 56px;
  mask-image: radial-gradient(ellipse at 50% 38%, #000 0%, transparent 74%);
  pointer-events: none;
}

.glow {
  position: absolute;
  border-radius: 50%;
  filter: blur(90px);
  pointer-events: none;
}

.glow-a {
  top: -220px;
  left: -180px;
  width: 640px;
  height: 640px;
  background: rgba(72, 101, 255, 0.32);
}

/* 左下青色，和右上紫团拉出对角光 */
.glow-b {
  left: -180px;
  bottom: -320px;
  width: 700px;
  height: 700px;
  background: rgba(58, 118, 255, 0.2);
}

/* 右下一点青色，避免整屏只有蓝紫、显得单薄 */
.glow-b2 {
  right: -220px;
  bottom: -260px;
  width: 620px;
  height: 620px;
  background: rgba(34, 170, 205, 0.14);
}

/* 紫团压在登录卡背后，玻璃才有可折射的色 */
.glow-c {
  top: 18%;
  right: 4%;
  width: 520px;
  height: 520px;
  background: rgba(150, 92, 240, 0.24);
}

/* 顶部一层极淡白光，把深色顶边从“死黑”里拉出来 */
.glow-d {
  top: -40%;
  left: 20%;
  width: 900px;
  height: 620px;
  background: radial-gradient(closest-side, rgba(255, 255, 255, 0.1), transparent);
  filter: blur(40px);
}

.brand {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 26px 34px;
}

.brand-mark {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 9px;
  background: linear-gradient(135deg, #6b86ff, #3f5fe0);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.3), 0 6px 18px -8px rgba(63, 95, 224, 0.9);
  color: #fff;
  font-size: 14px;
  font-weight: 600;
}

.brand-name {
  font-size: 14px;
  font-weight: 600;
  letter-spacing: 0.01em;
}

.brand-split {
  width: 1px;
  height: 12px;
  background: rgba(255, 255, 255, 0.16);
}

.brand-sub {
  color: rgba(231, 236, 246, 0.52);
  font-size: 12px;
  letter-spacing: 0.02em;
}

.stage {
  position: relative;
  z-index: 2;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 392px;
  align-items: center;
  gap: 80px;
  width: 100%;
  max-width: 1080px;
  margin: 0 auto;
  padding: 24px 34px 40px;
  flex: 1;
}

.eyebrow {
  margin: 0 0 18px;
  color: rgba(140, 165, 255, 0.72);
  font-size: 11px;
  font-weight: 500;
  letter-spacing: 0.18em;
  text-transform: uppercase;
}

.pitch h1 {
  margin: 0 0 18px;
  font-size: 40px;
  font-weight: 600;
  line-height: 1.24;
  letter-spacing: -0.025em;
}

.lede {
  max-width: 420px;
  margin: 0 0 30px;
  color: rgba(231, 236, 246, 0.56);
  font-size: 14px;
  line-height: 1.7;
}

.points {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
  color: rgba(231, 236, 246, 0.7);
  font-size: 13px;
}

.points li {
  display: flex;
  align-items: center;
  gap: 10px;
}

.points li::before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: rgba(120, 148, 255, 0.9);
  box-shadow: 0 0 0 3px rgba(120, 148, 255, 0.12);
}

.card {
  padding: 30px 30px 24px;
  position: relative;
  border: 1px solid rgba(255, 255, 255, 0.14);
  border-radius: 20px;
  background: linear-gradient(180deg, rgba(20, 26, 42, 0.78), rgba(11, 16, 27, 0.72));
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.16), 0 40px 90px -46px rgba(0, 0, 0, 0.95);
  backdrop-filter: blur(26px) saturate(140%);
  -webkit-backdrop-filter: blur(26px) saturate(140%);
}

.card::before {
  content: '';
  position: absolute;
  top: -1px;
  right: 24%;
  left: 24%;
  height: 1px;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.18), transparent);
}

.card h2 {
  margin: 0 0 6px;
  font-size: 19px;
  font-weight: 600;
  letter-spacing: -0.01em;
}

.card-sub {
  margin: 0 0 22px;
  color: rgba(231, 236, 246, 0.5);
  font-size: 12px;
}

.card :deep(.el-form-item) {
  margin-bottom: 16px;
}

.card :deep(.el-form-item__label) {
  padding-bottom: 6px;
  color: rgba(231, 236, 246, 0.62);
  font-size: 12px;
  line-height: 1.4;
}

.card :deep(.el-input__wrapper) {
  padding: 1px 12px;
  border-radius: 9px;
  background: rgba(255, 255, 255, 0.07);
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.14);
  transition: box-shadow 0.16s ease, background 0.16s ease;
}

.card :deep(.el-input__wrapper:hover) {
  background: rgba(255, 255, 255, 0.085);
}

.card :deep(.el-input__wrapper.is-focus) {
  background: rgba(255, 255, 255, 0.09);
  box-shadow: inset 0 0 0 1px rgba(124, 150, 255, 0.75), 0 0 0 3px rgba(91, 120, 255, 0.16);
}

.card :deep(.el-input__inner) {
  height: 36px;
  border-radius: 8px;
  color: #eef2fa;
}

/* Chrome / Safari 自动填充会强制白底黑字，把深色输入框刷成一块白 */
.card :deep(.el-input__inner:-webkit-autofill),
.card :deep(.el-input__inner:-webkit-autofill:hover),
.card :deep(.el-input__inner:-webkit-autofill:focus) {
  -webkit-text-fill-color: #eef2fa;
  -webkit-box-shadow: 0 0 0 1000px #1b2233 inset;
  box-shadow: 0 0 0 1000px #1b2233 inset;
  caret-color: #eef2fa;
  transition: background-color 100000s ease-in-out 0s;
}

.card :deep(.el-input__inner::placeholder) {
  color: rgba(231, 236, 246, 0.34);
}

.card :deep(.el-input__password) {
  color: rgba(231, 236, 246, 0.45);
}

.submit.el-button {
  width: 100%;
  height: 40px;
  margin-top: 4px;
  border: none;
  border-radius: 9px;
  background: linear-gradient(135deg, #6b86ff, #3f5fe0);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.24), 0 12px 28px -14px rgba(63, 95, 224, 1);
  font-weight: 500;
  letter-spacing: 0.02em;
}

.submit.el-button:hover,
.submit.el-button:focus {
  background: linear-gradient(135deg, #7b93ff, #4a68e6);
}

.foot {
  margin: 18px 0 0;
  color: rgba(231, 236, 246, 0.36);
  font-size: 11px;
  text-align: center;
}

.page-foot {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 0 34px 26px;
  color: rgba(231, 236, 246, 0.3);
  font-size: 11px;
  letter-spacing: 0.02em;
}

.dot {
  width: 3px;
  height: 3px;
  border-radius: 50%;
  background: rgba(231, 236, 246, 0.24);
}

@media (max-width: 1080px) {
  .stage {
    grid-template-columns: minmax(0, 1fr) 340px;
    gap: 36px;
    padding: 16px 32px 32px;
  }

  .pitch h1 {
    font-size: 30px;
  }

  .lede {
    font-size: 13px;
  }
}

@media (max-width: 820px) {
  .stage {
    grid-template-columns: minmax(0, 1fr);
    gap: 32px;
    max-width: 420px;
    padding-top: 8px;
  }

  .pitch {
    display: none;
  }
}

@media (max-height: 700px) {
  .brand {
    padding: 18px 24px;
  }

  .stage {
    padding-bottom: 20px;
  }
}

/* 不支持背景模糊时退回实底，避免“玻璃变透明、字看不清” */
@supports not (backdrop-filter: blur(1px)) {
  .card {
    background: #161d2b;
  }
}
</style>