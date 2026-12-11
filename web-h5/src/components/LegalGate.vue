<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import { COLLECT_SUMMARY } from '../content/legal'
import { useLegalStore } from '../stores/legal'

const legal = useLegalStore()
const route = useRoute()
const rejected = ref(false)

/**
 * 协议页自己要能看清正文，所以打开展示协议时收起弹窗；
 * 返回后仍处于未同意状态，弹窗会重新盖住——同意与否不能靠「看过就算」。
 */
const suppressed = computed(
  () => route.path.startsWith('/policy') || route.path === '/about'
)
const visible = computed(() => !legal.accepted && !suppressed.value)

function accept() {
  legal.accept()
}
</script>

<template>
  <div v-if="visible" class="gate" role="dialog" aria-modal="true" aria-labelledby="gate-title">
    <div class="sheet">
      <div class="mark">易宸</div>

      <template v-if="!rejected">
        <h1 id="gate-title">欢迎使用易宸短剧</h1>
        <p class="lead">为了向你提供服务，我们会收集以下信息：</p>
        <ul class="collect">
          <li v-for="item in COLLECT_SUMMARY" :key="item">{{ item }}</li>
        </ul>
        <p class="links">
          请阅读并同意
          <router-link to="/policy/terms">《用户协议》</router-link>
          与
          <router-link to="/policy/privacy">《隐私政策》</router-link>
        </p>
        <button class="btn btn-primary primary" @click="accept">同意并继续</button>
        <button class="reject" @click="rejected = true">不同意</button>
      </template>

      <template v-else>
        <h1 id="gate-title">不同意将无法使用</h1>
        <p class="lead">
          易宸短剧需要手机号登录，观看记录、追剧和金币都依赖账号。不同意上述协议，我们无法提供这些功能。
        </p>
        <button class="btn btn-primary primary" @click="rejected = false">再看一遍协议</button>
        <button class="reject" @click="accept">同意并继续</button>
      </template>
    </div>
  </div>
</template>

<style scoped>
.gate {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgba(4, 4, 6, 0.82);
  backdrop-filter: blur(10px);
}

.sheet {
  width: 100%;
  max-width: 480px;
  padding: 26px 22px calc(22px + var(--safe-bottom));
  border-radius: 22px 22px 0 0;
  background: linear-gradient(180deg, #17171c, #0d0d10);
  border-top: 1px solid var(--line-strong);
  box-shadow: 0 -18px 50px rgba(0, 0, 0, 0.6);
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
}

h1 {
  margin: 16px 0 0;
  font-size: 21px;
  font-weight: 800;
  letter-spacing: 0.4px;
}

.lead {
  margin: 10px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text-2);
}

.collect {
  margin: 10px 0 0;
  padding-left: 18px;
  font-size: 12px;
  line-height: 1.9;
  color: var(--muted);
}

.links {
  margin: 14px 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--muted);
}

.links a {
  color: var(--accent);
  text-decoration: none;
}

.primary {
  width: 100%;
  height: 48px;
  margin-top: 18px;
  font-size: 15px;
}

.reject {
  width: 100%;
  margin-top: 10px;
  padding: 8px 0;
  font-size: 13px;
  color: var(--muted);
}
</style>