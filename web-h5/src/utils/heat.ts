/** 热度展示：一万以上写「万」，否则原值。首页、搜索、榜单共用一份口径。 */
export function heatLabel(heat: number): string {
  if (heat >= 10000) return `${(heat / 10000).toFixed(1)} 万`
  return String(heat)
}
