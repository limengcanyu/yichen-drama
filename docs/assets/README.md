# docs/assets

文档站（`docs/index.html`）用到的前端资源，全部随仓库提交，不依赖任何 CDN——国内网络打开 GitHub Pages 也不会因为外链脚本卡住半页。

| 文件 | 用途 | 版本 | 许可 |
| --- | --- | --- | --- |
| `docsify.min.js` | 把 `docs/*.md` 渲染成单页站点 | 4.13.1 | MIT |
| `vue.css` | docsify 的 vue 主题，本站只在其上覆盖了黑金配色 | 4.13.1 | MIT |
| `search.min.js` | 站内搜索插件（全文，最多 3 级标题） | 4.13.1 | MIT |
| `swagger-ui/*` | `docs/api.html` 的接口文档渲染（`swagger-ui-bundle.js` 1.4MB + preset + css，另带 LICENSE/NOTICE） | 5.30.2 | Apache-2.0 |

来源均为 npm 包：`docsify@4.13.1`（`lib/` 与 `lib/themes/`、`lib/plugins/`）与 `swagger-ui-dist@5.30.2`。升级时替换同名文件并更新本表版本号即可，不需要构建步骤。

`swagger-ui/` 只放渲染必需的三个文件（bundle、standalone-preset、css）与许可文件，`.map`、oauth 回调页、favicon 都没放——`docs/api.html` 不做 OAuth、不调试源码。

配色覆盖写在 `docs/index.html` 的 `<style>` 里：主色 `#c99a4b`（与观众端 H5 同一套黑金），封面用 `!important` 压掉 docsify 随机生成的渐变背景。
另外 `docs/.nojekyll`（空文件）是必需项，不是遗留垃圾：GitHub Pages 默认启用 Jekyll，会把 `_` 开头的文件排除在发布之外，`_sidebar.md` 与 `_coverpage.md` 正好中招。这个文件让 Pages 直接静态托管 `docs/` 全部文件，删了侧边栏和封面就会 404。
