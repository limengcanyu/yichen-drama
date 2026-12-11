<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { LEGAL_DOCS } from '../content/legal'

const props = defineProps<{ doc: 'privacy' | 'terms' }>()
const router = useRouter()
const content = computed(() => LEGAL_DOCS[props.doc])

function back() {
  if (window.history.length > 1) router.back()
  else void router.push('/')
}
</script>

<template>
  <main class="legal">
    <header class="bar">
      <button class="icon" aria-label="返回" @click="back">
        <svg viewBox="0 0 24 24"><path d="M15 5 8 12l7 7" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
      </button>
      <h1>{{ content.title }}</h1>
    </header>

    <p class="demo">演示文本：本仓库为演示项目，正式上线前须由法务定稿，并以定稿版本替换。</p>

    <p class="meta">更新日期：{{ content.updatedAt }}</p>
    <p class="intro">{{ content.intro }}</p>

    <section v-for="section in content.sections" :key="section.heading" class="section">
      <h2>{{ section.heading }}</h2>
      <p v-for="(para, i) in section.paragraphs" :key="i">{{ para }}</p>
      <ul v-if="section.items?.length">
        <li v-for="item in section.items" :key="item">{{ item }}</li>
      </ul>
    </section>

    <p class="foot">易宸短剧 · 本文本版本 {{ content.updatedAt }}</p>
  </main>
</template>

<style scoped>
.legal {
  min-height: 100vh;
  padding: 14px 20px 40px;
  background: var(--bg);
}

.bar {
  position: sticky;
  top: 0;
  z-index: 5;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 0 12px;
  background: linear-gradient(180deg, var(--bg) 70%, transparent);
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
  letter-spacing: 0.3px;
}

.demo {
  margin: 0 0 14px;
  padding: 9px 12px;
  border-radius: var(--radius-s);
  background: rgba(255, 192, 70, 0.1);
  border: 1px solid rgba(255, 192, 70, 0.24);
  color: #ffd28a;
  font-size: 11px;
  line-height: 1.6;
}

.meta {
  font-size: 11px;
  color: var(--muted);
}

.intro {
  margin-top: 10px;
  font-size: 13px;
  line-height: 1.85;
  color: var(--text-2);
}

.section {
  margin-top: 22px;
}

h2 {
  font-size: 14px;
  font-weight: 700;
  color: var(--text);
}

.section p {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.9;
  color: var(--text-2);
}

.section ul {
  margin: 8px 0 0;
  padding-left: 18px;
  font-size: 13px;
  line-height: 1.9;
  color: var(--text-2);
}

.section li + li {
  margin-top: 2px;
}

.foot {
  margin-top: 30px;
  text-align: center;
  font-size: 10px;
  color: #44444c;
  letter-spacing: 0.5px;
}
</style>