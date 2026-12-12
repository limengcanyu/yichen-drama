/**
 * 封面图路径：真实运营封面走 coverUrl（RustFS 预签名），演示数据回落本地兜底图。
 * 兜底图有 WebP 版本，远端路径不猜后缀——运营上传什么就是什么。
 */
export interface PosterSources {
  /** 主图（jpg 或远端地址），同时也是 WebP 不可用时的兜底 */
  src: string
  /** 本地兜底图的 WebP 版本；远端封面为 null */
  webpSrc: string | null
}

export function posterSources(dramaId: number, coverUrl?: string | null): PosterSources {
  if (coverUrl) {
    return { src: coverUrl, webpSrc: null }
  }
  return {
    src: `/covers/${dramaId}.jpg`,
    webpSrc: `/covers/${dramaId}.webp`
  }
}