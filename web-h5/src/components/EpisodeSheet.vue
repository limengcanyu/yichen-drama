<script setup lang="ts">
import { computed } from 'vue'
import type { Episode } from '../api/types'

const props = defineProps<{
  episodes: Episode[]
  current: number
  autoplay: boolean
  speed: number
  profiles: string[]
  level: number
  /** 实际在播的档位（自动模式下由 hls 改写），-1 表示还没定 */
  activeLevel?: number
}>()

const emit = defineEmits<{
  (e: 'select', no: number): void
  (e: 'close'): void
  (e: 'update:autoplay', value: boolean): void
  (e: 'update:speed', value: number): void
  (e: 'selectLevel', index: number): void
}>()

const speeds = [0.75, 1, 1.25, 1.5, 2]

/** 自动模式下把实际档位写出来，用户才知道自己在看几档 */
const activeLabel = computed(() => {
  const index = props.activeLevel ?? -1
  return index >= 0 && index < props.profiles.length ? props.profiles[index] : ''
})

function pick(no: number) {
  emit('select', no)
}

function toggleAutoplay() {
  emit('update:autoplay', !props.autoplay)
}

function pickSpeed(value: number) {
  emit('update:speed', value)
}
</script>

<template>
  <div class="mask" @click.self="emit('close')">
    <section class="sheet" role="dialog" aria-label="选集">
      <div class="handle"></div>

      <header class="head">
        <p class="title">选集</p>
        <p class="sub">{{ episodes.length ? `共 ${episodes.length} 集` : '还在剪辑中' }}</p>
      </header>

      <div v-if="episodes.length" class="grid">
        <button
          v-for="e in episodes"
          :key="e.no"
          class="cell"
          :class="{ on: e.no === current, locked: e.locked }"
          @click="pick(e.no)"
        >
          <span class="no">{{ e.no }}</span>
          <span v-if="e.locked" class="lock">
            <svg viewBox="0 0 24 24" aria-hidden="true">
              <path d="M7.6 10.4V8.2a4.4 4.4 0 0 1 8.8 0v2.2" fill="none" stroke="currentColor" stroke-width="1.8" />
              <rect x="5.4" y="10.4" width="13.2" height="8.6" rx="2.2" fill="currentColor" />
            </svg>
            {{ e.coinPrice }}
          </span>
        </button>
      </div>

      <p v-else class="sheet-empty">这一部还没转好码，选集稍后就有</p>

      <div v-if="episodes.length" class="rows">
        <div class="row">
          <span class="label">自动连播</span>
          <button class="switch" :class="{ on: autoplay }" @click="toggleAutoplay">
            <span class="dot"></span>
          </button>
        </div>

        <div class="row">
          <span class="label">倍速</span>
          <div class="chips">
            <button
              v-for="s in speeds"
              :key="s"
              :class="{ active: Math.abs(speed - s) < 0.01 }"
              @click="pickSpeed(s)"
            >
              {{ s }}×
            </button>
          </div>
        </div>

        <div v-if="profiles.length" class="row">
          <span class="label">清晰度</span>
          <div class="chips">
            <button :class="{ active: level === -1 }" @click="emit('selectLevel', -1)">
              自动{{ level === -1 && activeLabel ? `（${activeLabel}）` : '' }}
            </button>
            <button
              v-for="(p, i) in profiles"
              :key="p"
              :class="{ active: level === i }"
              @click="emit('selectLevel', i)"
            >
              {{ p }}
            </button>
          </div>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.mask {
  position: fixed;
  inset: 0;
  z-index: 40;
  display: flex;
  align-items: flex-end;
  justify-content: center;
  background: rgba(0, 0, 0, 0.55);
  backdrop-filter: blur(2px);
}

.sheet {
  width: min(480px, 100%);
  max-height: 76vh;
  display: flex;
  flex-direction: column;
  padding: 8px 16px calc(16px + var(--safe-bottom));
  border-radius: var(--radius-l) var(--radius-l) 0 0;
  background: var(--bg);
  border-top: 1px solid var(--line);
  box-shadow: 0 -20px 60px rgba(0, 0, 0, 0.6);
}

.handle {
  width: 36px;
  height: 4px;
  margin: 4px auto 10px;
  border-radius: var(--radius-pill);
  background: var(--line-strong);
}

.head {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.title {
  font-size: 16px;
  font-weight: 700;
}

.sub {
  font-size: 11px;
  color: var(--muted);
}

.sheet-empty {
  margin: 18px 0 10px;
  padding: 18px 0;
  text-align: center;
  font-size: 12px;
  line-height: 1.6;
  color: rgba(255, 255, 255, 0.5);
  border: 1px dashed rgba(255, 255, 255, 0.12);
  border-radius: var(--radius-m);
}

.grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 8px;
  overflow-y: auto;
  margin: 12px -2px;
  padding: 2px;
}

.cell {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  height: 46px;
  border-radius: var(--radius-s);
  font-size: 14px;
  font-weight: 600;
  color: var(--text-2);
  background: var(--surface);
  border: 1px solid var(--line);
  transition:
    background var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out);
}

/* 锁定集：底再暗一档，数字退到次要 */
.cell.locked {
  background: var(--surface-2);
}

.cell.locked .no {
  color: var(--text-2);
  opacity: 0.66;
}

.cell.on {
  background: var(--accent-grad);
  border-color: transparent;
  color: #fff;
  box-shadow: 0 6px 16px -8px rgba(255, 45, 85, 0.9);
}

.cell.locked .lock {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  font-size: 9px;
  font-weight: 500;
  color: var(--gold);
}

.cell.locked .lock svg {
  width: 9px;
  height: 9px;
}

.cell.on.locked .lock {
  color: #fff;
}

.cell.on .no {
  opacity: 1;
}

.rows {
  border-top: 1px solid var(--line);
  padding-top: 6px;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 0;
}

.label {
  font-size: 13px;
  color: var(--text-2);
}

.chips {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.chips button {
  padding: 5px 10px;
  border-radius: var(--radius-pill);
  font-size: 12px;
  color: var(--text-2);
  background: var(--surface);
  border: 1px solid var(--line);
  transition:
    background var(--dur-fast) var(--ease-out),
    border-color var(--dur-fast) var(--ease-out),
    color var(--dur-fast) var(--ease-out);
}

.chips button.active {
  color: #fff;
  background: var(--accent-grad);
  border-color: transparent;
  font-weight: 600;
}

.switch {
  position: relative;
  width: 44px;
  height: 26px;
  border-radius: var(--radius-pill);
  background: var(--surface-2);
  border: 1px solid var(--line);
  transition:
    background var(--dur) var(--ease-out),
    border-color var(--dur) var(--ease-out);
}

.switch .dot {
  position: absolute;
  top: 3px;
  left: 3px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--muted);
  transition:
    transform var(--dur) var(--ease-out),
    background var(--dur) var(--ease-out);
}

.switch.on {
  background: var(--accent-soft);
  border-color: var(--accent);
}

/* 位移走 transform：left 触发重排，而且原来根本没写过渡 */
.switch.on .dot {
  transform: translateX(18px);
  background: var(--accent);
}
</style>