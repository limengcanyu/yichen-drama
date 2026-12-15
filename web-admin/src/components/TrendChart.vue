<script setup lang="ts">
/**
 * 折线趋势图（TrendChart）。
 *
 * 后台三处图（看板双线双轴、单剧洞察、专题效果页）原本各写一套 SVG、hover 与
 * tooltip，这里收成一套。不引图表库：后台首屏 gzip 刚从 373KB 压到 145KB，
 * 为两张折线图拉一个库不划算。
 *
 * 绘制规则沿用原来的纯函数（`utils/dashboard`）：每条序列按自身最大值归一化，
 * 单点居中、全 0 贴底，坐标永不越界。
 *
 * 两种 tooltip 皮肤按页面保留原样：
 * - `card`：白底卡片贴顶，看板用它（配实心圆点）；
 * - `bubble`：深色小气泡跟着点走，两个洞察页用它（配空心圆点）。
 */
import { computed, ref, useId } from 'vue'
import { axisLabels, chartPoints, niceMax, smoothPath } from '../utils/dashboard'
import type { TrendSeries } from './trend'

const props = withDefaults(
  defineProps<{
    dates: string[]
    series: TrendSeries[]
    /** 传了才出右轴，读数取第二条序列 */
    rightFormat?: (value: number) => string
    /** 左轴数字格式，默认原样输出 */
    leftFormat?: (value: number) => string
    /** 左轴上限，不传就按第一条序列取 niceMax（页面要整数刻度时可以自己算好传进来） */
    maxValue?: number
    emptyText?: string
    ariaLabel?: string
    /** 左轴宽度（px）：金额刻度要宽一些 */
    axisWidth?: number
    tipVariant?: 'card' | 'bubble'
  }>(),
  {
    rightFormat: undefined,
    leftFormat: undefined,
    maxValue: undefined,
    emptyText: '区间内还没有数据',
    ariaLabel: '趋势图',
    axisWidth: 48,
    tipVariant: 'bubble',
  },
)

const WIDTH = 600
const HEIGHT = 160

/** 同页多图时渐变 id 必须唯一，否则第二张图会引用第一张的渐变 */
const uid = useId().replace(/[^a-zA-Z0-9_-]/g, '')

const fmt = (value: number) => String(value)

const isEmpty = computed(
  () => !props.dates.length || props.series.every((s) => s.values.every((v) => v <= 0)),
)

const labels = computed(() => axisLabels(props.dates, 7))

const leftMax = computed(() => props.maxValue ?? niceMax(props.series[0]?.values ?? []))
const rightMax = computed(() => (props.rightFormat ? niceMax(props.series[1]?.values ?? []) : 0))

const paths = computed(() => props.series.map((s) => smoothPath(s.values, WIDTH, HEIGHT)))
const areas = computed(() =>
  props.series.map((s, i) =>
    s.area && paths.value[i] ? `${paths.value[i]} L ${WIDTH} ${HEIGHT} L 0 ${HEIGHT} Z` : '',
  ),
)

const hoverIndex = ref<number | null>(null)

/** 悬停读数：竖线位置 + 每条线的落点，一次算好给模板用。 */
const hover = computed(() => {
  const index = hoverIndex.value
  const count = props.dates.length
  if (index == null || !count) return null
  const tops = props.series.map((s) => {
    const point = chartPoints(s.values, WIDTH, HEIGHT)[index]
    return point ? (point.y / HEIGHT) * 100 : 0
  })
  return { index, left: count <= 1 ? 50 : (index / (count - 1)) * 100, tops, top: tops[0] ?? 0 }
})

function onMove(event: MouseEvent) {
  const count = props.dates.length
  if (!count) return
  const rect = (event.currentTarget as HTMLElement).getBoundingClientRect()
  if (!rect.width) return
  const ratio = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width))
  hoverIndex.value = Math.round(ratio * (count - 1))
}

function valueAt(series: TrendSeries, index: number): string {
  const value = series.values[index] ?? 0
  return (series.format ?? fmt)(value)
}

function tickText(value: number, format?: (v: number) => string): string {
  return (format ?? fmt)(value)
}
</script>

<template>
  <div
    class="trend"
    :class="[`tip-${tipVariant}`, { 'has-right': !!rightFormat }]"
    :style="{ '--trend-axis-w': `${axisWidth}px` }"
  >
    <div v-if="isEmpty" class="empty-chart">{{ emptyText }}</div>
    <template v-else>
      <div class="plot-wrap">
        <div class="axis">
          <span>{{ tickText(leftMax, leftFormat) }}</span>
          <span>{{ tickText(Math.round(leftMax / 2), leftFormat) }}</span>
          <span>0</span>
        </div>

        <div class="plot" @mousemove="onMove" @mouseleave="hoverIndex = null">
          <svg
            class="chart"
            :viewBox="`0 0 ${WIDTH} ${HEIGHT}`"
            preserveAspectRatio="none"
            role="img"
            :aria-label="ariaLabel"
          >
            <defs>
              <linearGradient
                v-for="(s, i) in series"
                :id="`yc-trend-${uid}-${i}`"
                :key="`grad-${s.key}`"
                x1="0"
                y1="0"
                x2="0"
                y2="1"
              >
                <stop offset="0%" :stop-color="s.color" stop-opacity="0.2" />
                <stop offset="100%" :stop-color="s.color" stop-opacity="0" />
              </linearGradient>
            </defs>
            <line
              v-for="i in 4"
              :key="`grid-${i}`"
              x1="0"
              :y1="((i - 1) * HEIGHT) / 3"
              :x2="WIDTH"
              :y2="((i - 1) * HEIGHT) / 3"
              class="grid"
            />
            <template v-for="(s, i) in series" :key="`line-${s.key}`">
              <path v-if="areas[i]" :d="areas[i]" :fill="`url(#yc-trend-${uid}-${i})`" />
              <path :d="paths[i]" class="line" :style="{ stroke: s.color }" />
            </template>
          </svg>

          <template v-if="hover">
            <span class="hover-line" :style="{ left: `${hover.left}%` }" />
            <span
              v-for="(s, i) in series"
              :key="`dot-${s.key}`"
              class="hover-dot"
              :style="{
                left: `${hover.left}%`,
                top: `${hover.tops[i]}%`,
                background: s.color,
              }"
            />
            <div
              class="tip"
              :class="{ flip: hover.left > 68, below: tipVariant === 'bubble' && hover.top < 22 }"
              :style="
                tipVariant === 'card'
                  ? { left: `${hover.left}%` }
                  : { left: `${hover.left}%`, top: `${hover.top}%` }
              "
            >
              <slot name="tip" :index="hover.index" :left="hover.left">
                <span class="tip-date">{{ dates[hover.index] }}</span>
                <span v-for="s in series" :key="`tip-${s.key}`" class="tip-row">
                  <i class="swatch" :style="{ background: s.color }" />{{ s.label }}
                  {{ valueAt(s, hover.index) }}
                </span>
              </slot>
            </div>
          </template>
        </div>

        <div v-if="rightFormat" class="axis axis-right">
          <span>{{ tickText(rightMax, rightFormat) }}</span>
          <span>{{ tickText(Math.round(rightMax / 2), rightFormat) }}</span>
          <span>0</span>
        </div>
      </div>

      <div class="x-axis">
        <span v-for="(label, index) in labels" :key="index">{{ label }}</span>
      </div>

      <slot name="foot" />
    </template>
  </div>
</template>

<style scoped>
.plot-wrap {
  display: flex;
  gap: 10px;
  padding-top: 6px;
}

.axis {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  width: var(--trend-axis-w, 48px);
  height: var(--trend-h, clamp(150px, 18vh, 230px));
  flex: none;
  color: var(--yc-ink-3);
  font-size: 11px;
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.axis span {
  white-space: nowrap;
}

.axis-right {
  width: 40px;
  text-align: left;
}

.plot {
  position: relative;
  flex: 1;
  min-width: 0;
  height: var(--trend-h, clamp(150px, 18vh, 230px));
  cursor: crosshair;
}

.chart {
  display: block;
  width: 100%;
  height: 100%;
  overflow: visible;
}

.grid {
  stroke: var(--yc-line);
  stroke-width: 1;
  stroke-dasharray: 4 4;
  vector-effect: non-scaling-stroke;
}

.line {
  fill: none;
  stroke-width: 2;
  vector-effect: non-scaling-stroke;
  stroke-linejoin: round;
  stroke-linecap: round;
}

.hover-line {
  position: absolute;
  top: 0;
  bottom: 0;
  width: 1px;
  background: var(--yc-border-strong);
  transform: translateX(-0.5px);
  pointer-events: none;
}

.hover-dot {
  position: absolute;
  width: 8px;
  height: 8px;
  border: 2px solid var(--yc-surface);
  border-radius: 50%;
  transform: translate(-50%, -50%);
  pointer-events: none;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.25);
}

.tip {
  position: absolute;
  z-index: 2;
  display: flex;
  flex-direction: column;
  gap: 3px;
  padding: 7px 9px;
  border-radius: 7px;
  font-size: 11px;
  line-height: 1.5;
  white-space: nowrap;
  pointer-events: none;
}

.tip-date {
  font-variant-numeric: tabular-nums;
}

.tip-row {
  display: flex;
  align-items: center;
  gap: 5px;
}

.swatch {
  display: inline-block;
  width: 8px;
  height: 8px;
  flex: none;
  border-radius: 2px;
}

/* 深色气泡：跟着点走 */
.tip-bubble .tip {
  background: var(--yc-side);
  color: var(--yc-surface);
  transform: translate(10px, calc(-100% - 6px));
  box-shadow: 0 6px 16px rgba(17, 21, 30, 0.24);
}

.tip-bubble .tip.flip {
  transform: translate(calc(-100% - 10px), calc(-100% - 6px));
}

/* 点贴着顶边时气泡改到点下方，别盖住面板标题与切换器 */
.tip-bubble .tip.below {
  transform: translate(10px, 14px);
}

.tip-bubble .tip.below.flip {
  transform: translate(calc(-100% - 10px), 14px);
}

.tip-bubble .tip-date {
  color: rgba(255, 255, 255, 0.6);
}

/* 白底卡片：贴顶不跟点，看板沿用这个皮肤 */
.tip-card .tip {
  top: 2px;
  font-size: 12px;
  min-width: 132px;
  border: 1px solid var(--yc-border);
  background: var(--yc-surface);
  color: var(--yc-ink);
  transform: translateX(10px);
  box-shadow: var(--yc-shadow);
}

.tip-card .tip.flip {
  transform: translateX(calc(-100% - 10px));
}

.tip-card .tip-date {
  color: var(--yc-ink-3);
}

.x-axis {
  display: flex;
  margin: 8px 0 0 calc(var(--trend-axis-w, 48px) + 10px);
  color: var(--yc-ink-3);
  font-size: 11px;
}

.has-right .x-axis {
  margin-right: 50px;
}

.x-axis span {
  flex: 1;
  text-align: center;
}

.x-axis span:first-child {
  text-align: left;
}

.x-axis span:last-child {
  text-align: right;
}

.empty-chart {
  display: flex;
  align-items: center;
  justify-content: center;
  height: var(--trend-h, clamp(150px, 18vh, 230px));
  color: var(--yc-ink-3);
  font-size: 13px;
}
</style>