/** 趋势图组件（`components/TrendChart.vue`）的入参类型，页面与组件共用一份。 */

export interface TrendSeries {
  key: string
  label: string
  /** 直接给 CSS 颜色，如 'var(--yc-primary)' */
  color: string
  values: number[]
  /** tooltip 与 y 轴的数字格式，默认原样输出 */
  format?: (value: number) => string
  /** 是否在折线下方铺渐变面积 */
  area?: boolean
}