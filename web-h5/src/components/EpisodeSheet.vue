<script setup lang="ts">
import type { Episode } from '../api/types'

const props = defineProps<{
  episodes: Episode[]
  current: number
  autoplay: boolean
  speed: number
  profiles: string[]
  level: number
}>()

const emit = defineEmits<{
  (e: 'select', no: number): void
  (e: 'close'): void
  (e: 'update:autoplay', value: boolean): void
  (e: 'update:speed', value: number): void
  (e: 'selectLevel', index: number): void
}>()

const speeds = [0.75, 1, 1.25, 1.5, 2]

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
        <p class="sub">共 {{ episodes.length }} 集</p>
      </header>

      <div class="grid">
        <button
          v-for="e in episodes"
          :key="e.no"
          class="cell"
          :class="{ on: e.no === current, locked: e.locked }"
          @click="pick(e.no)"
        >
          <span class="no">{{ e.no }}</span>
          <span v-if="e.locked" class="lock">🔒 {{ e.coinPrice }}</span>
        </button>
      </div>

      <div class="rows">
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
            <button :class="{ active: level === -1 }" @click="emit('selectLevel', -1)">自动</button>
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
  border-radius: 22px 22px 0 0;
  background: var(--bg);
  border-top: 1px solid var(--line);
  box-shadow: 0 -20px 60px rgba(0, 0, 0, 0.6);
}

.handle {
  width: 36px;
  height: 4px;
  margin: 4px auto 10px;
  border-radius: 999px;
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
  border-radius: 10px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-2);
  background: var(--surface);
  border: 1px solid var(--line);
}

.cell.on {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
}

.cell.locked .lock {
  font-size: 9px;
  font-weight: 500;
  color: var(--gold);
}

.cell.on.locked .lock {
  color: #fff;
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
  border-radius: 999px;
  font-size: 12px;
  color: var(--text-2);
  background: var(--surface);
  border: 1px solid var(--line);
}

.chips button.active {
  color: #fff;
  background: var(--accent);
  border-color: var(--accent);
  font-weight: 600;
}

.switch {
  position: relative;
  width: 44px;
  height: 26px;
  border-radius: 999px;
  background: var(--surface-2);
  border: 1px solid var(--line);
}

.switch .dot {
  position: absolute;
  top: 3px;
  left: 3px;
  width: 18px;
  height: 18px;
  border-radius: 50%;
  background: var(--muted);
}

.switch.on {
  background: var(--accent-soft);
  border-color: var(--accent);
}

.switch.on .dot {
  left: 21px;
  background: var(--accent);
}
</style>