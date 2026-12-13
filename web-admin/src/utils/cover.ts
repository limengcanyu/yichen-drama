/**
 * 没有封面的剧：按标题取一个稳定的色调。
 *
 * 同一个标题永远落到同一档，列表、洞察页、编辑页看到的是同一块颜色；
 * 五档都是低饱和渐变，不至于比真实封面更抢眼。
 */
const COVER_TONES = ['a', 'b', 'c', 'd', 'e'] as const

export type CoverTone = (typeof COVER_TONES)[number]

export function coverTone(title: string): CoverTone {
  let hash = 0
  for (let i = 0; i < title.length; i += 1) hash = (hash * 31 + title.charCodeAt(i)) % 10007
  return COVER_TONES[hash % COVER_TONES.length]
}