<script setup lang="ts">
import { useRouter } from 'vue-router'
import { APP_META } from '../content/about'

const router = useRouter()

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
</style>