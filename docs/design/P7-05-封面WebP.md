# P7-05 封面 WebP

- 状态：已完成（2026-12-12）
- 来源：`docs/audit/2026-12-12-项目审核.md` 的 B-05
- 范围：本地兜底封面（`web-h5/public/covers/`）转 WebP + `<picture>` 兜底；不改运营上传链路

## 一、要解决的问题

首页、剧场、榜单、搜索四处都靠 `PosterCover` 展示封面，演示数据走本地兜底图 `/covers/{dramaId}.jpg`，六张合计 693KB（单张 77–188KB）。首屏一次要拉 6–10 张，移动端流量与首屏时间都被这几张图拖着。

审核结论里写的是「三张 149K/188K/116K」，P7-02 把演示数据扩到 6 部后总量更大了。

## 二、关键决策

| 编号 | 议题 | 结论 | 理由 |
| --- | --- | --- | --- |
| D-01 | 转码工具 | `ffmpeg -c:v libwebp` | 本机 `sips` 写不了 WebP（`Can't write format: org.webmproject.webp`），PIL 没装；ffmpeg 本来就在项目里做视频转码，不用再装依赖 |
| D-02 | 目标体积 | 单张 < 60KB | 审核给的目标；竖版 675×1200、显示宽度 ≤ 480，画质还能接受 |
| D-03 | 质量参数 | 默认 82，超标的单张降到 72 | 9302 是霓虹夜景（细节多），82 出来 73KB，降到 72 后 53KB；其余 31–46KB |
| D-04 | 保留 jpg 吗 | 保留，用 `<picture>` + `<source type="image/webp">` | WebP 覆盖率虽高，但落地页可能嵌在旧 WebView 里；`<picture>` 让不支持的浏览器自动回落 jpg，成本几行 |
| D-05 | 真实封面（RustFS）要不要转 | 不转 | 运营上传的是原图，走预签名 URL 直出。要做「上传即转 WebP」得在服务端接图片处理（JDK ImageIO 不认 WebP），是另一件事，不在本轮 |
| D-06 | WebP 不存在时 | `<source>` 加载失败自动回落 `<img>` 的 jpg | 新剧只放了 jpg 也不会有白图 |
| D-07 | 逻辑放哪 | 路径计算抽 `utils/poster.ts` 纯函数 | 组件里 `v-if` 分支没法测，抽出来能覆盖「有 coverUrl / 只有兜底 / 两者都有」三种情况 |

## 三、改动清单

- 新增 `web-h5/public/covers/9301–9306.webp`（质量 82，9302 用 72）
- 新增 `web-h5/src/utils/poster.ts` + `poster.test.ts`
- 改 `web-h5/src/components/PosterCover.vue`：`<picture>` + webp source + jpg 兜底

## 四、测试

| 用例 | 类型 | 断言 |
| --- | --- | --- |
| 有 coverUrl | 单元 | `src` 用 coverUrl，`webpSrc` 为空（不猜远端路径） |
| 无 coverUrl | 单元 | `src` 为 `/covers/{id}.jpg`，`webpSrc` 为 `/covers/{id}.webp` |
| 每次体积 | 命令 | 六张 webp 均 < 60KB |
| 页面回归 | 手工 | 首页/剧场/榜单/搜索封面正常显示，开发者工具里图片类型为 webp |

## 五、不做

- 运营上传链路的上传即转 WebP、CDN 图片处理（`?x-oss-process` 之类）。
- AVIF（浏览器覆盖率还差一截，收益小于兼容成本）。
- 响应式 `srcset` 多尺寸（当前一套 675×1200 够用）。

## 六、验收记录（2026-12-12）

体积：六张合计 712KB → 240KB（-66%），单张 31–54KB，全部 < 60KB。

| 文件 | jpg | webp | 质量参数 |
| --- | --- | --- | --- |
| 9301 | 149K | 46K | 82 |
| 9302 | 188K | 53K | 72（82 出来 73K，超目标） |
| 9303 | 116K | 31K | 82 |
| 9304 | 84K | 35K | 82 |
| 9305 | 77K | 31K | 82 |
| 9306 | 79K | 34K | 82 |

页面实测（内置浏览器）：首页 5 张封面的 `currentSrc` 全部是 `930*/webp`，`<picture>` 元素 5 个；剧场页三块封面视觉无异常，无拉伸变形。

单测 `poster.test.ts` 4 条；H5 全量 118 → 122，`vue-tsc` 与 `eslint` 均通过。

踩坑：`sips` 能读 WebP 但**写不了**（`Can't write format: org.webmproject.webp`），本机也没装 PIL/cwebp，最后用项目里已有的 ffmpeg（`-c:v libwebp -quality 82 -compression_level 6`）。