# 易宸短剧 · yichen-drama

面向移动端的竖屏短剧应用：剧集化内容 + 金币解锁付费。一套仓库同时包含**观众端 H5**、**运营后台**与**后端服务**，一条命令在本地跑起来，点开就有 6 部剧、12 集能播的内容（另有一部草稿剧只在后台可见）。

[![CI](https://github.com/limengcanyu/yichen-drama/actions/workflows/ci.yml/badge.svg)](https://github.com/limengcanyu/yichen-drama/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/limengcanyu/yichen-drama?label=release&color=c99a4b)](https://github.com/limengcanyu/yichen-drama/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![JDK](https://img.shields.io/badge/JDK-21-orange)
![Node](https://img.shields.io/badge/Node-20%2B-green)

<p align="center">
  <img src="docs/images/demo.gif" width="300" alt="首页 → 专题 → 剧详情 → 播放" />
</p>
<p align="center"><sub>首页（题材 chips 下是运营专题位）→ 专题页按运营顺序排剧 → 剧集详情与选集 → 单窗口播放（红果式单播放窗口，不是上下滑信息流）</sub></p>

<p align="center">
  <img src="docs/images/admin-dashboard.png" width="820" alt="运营后台数据看板" />
</p>
<p align="center">
  <img src="docs/images/admin-dramas.png" width="404" alt="剧集管理" />
  <img src="docs/images/admin-segments.png" width="404" alt="用户分群" />
</p>
<p align="center">
  <img src="docs/images/admin-collection-insight.png" width="820" alt="专题效果页" />
</p>
<p align="center"><sub>运营后台：数据看板、剧集管理、付费用户分群、专题效果（曝光 → 进入 → 点剧 → 看过）；深色侧栏与统一的设计 token，看板与列表页都不滚内容区（表格自己内滚、行高统一），订单流水、播放明细、操作日志同一套观感</sub></p>

> 仓库内**没有任何真实剧集**。所有封面与演示片段都是自制 / AI 生成的，可以安全分发，不会收到版权投诉。

## 30 秒跑起来

```bash
git clone git@github.com:limengcanyu/yichen-drama.git
cd yichen-drama
./scripts/dev.sh
```

前提只有四个：Docker、JDK 21、Node 20+、FFmpeg。脚本会检查它们，缺了直接告诉你装什么。

`dev.sh` 依次做这些事，每一步都幂等——已经起好的服务不会重复启动，再次运行只是检查一遍：

1. 起 MySQL / Redis / RustFS 三个依赖容器，等健康检查通过
2. 起后端 `:8080`，等 Flyway 迁移完成、接口返回 401（首次要下依赖，约 1 分钟）
3. 起观众端 `:5173` 与后台 `:5174`，等页面可访问
4. 灌 6 部剧的元数据，再走「上传 → 转码 → 就绪」的真实链路生成演示片段
5. 打印访问地址，日志落在 `.logs/`

各阶段耗时（MacBook / Docker Desktop，从零——清空数据卷、删掉 `deploy/.env`、`node_modules` 沿用已有的冷启动实测）：三个容器 + 后端 + 两个前端加起来约 1 分钟（观众端在启动后 58 秒就绪），剩下近 4 分钟全是 13 集样片的真实转码。**从零到能播约 5 分钟**；只想先看到界面，用 `--meta-only` 约 1 分钟（剧集显示「待转码」）。

| 端 | 地址 | 账号 |
| --- | --- | --- |
| 观众端 H5 | http://localhost:5173/ | 任意手机号登录：本地 Mock 通道会把验证码自动填进输入框 |
| 运营后台 | http://localhost:5174/ | `admin` / `yc-admin-dev-2026` |
| RustFS 控制台 | http://localhost:19001/ | `ycadmin` / `yichen-drama-dev-secret` |

常用开关：

```bash
./scripts/dev.sh --no-seed     # 只起服务，不灌数据
./scripts/dev.sh --meta-only   # 只灌元数据，剧集显示「待转码」
./scripts/dev.sh --stop        # 停掉后端与两个前端（容器保留）
```

宿主端口是本项目固定的：MySQL `13307`、Redis `16391`、RustFS `19000/19001`，与其它本地环境错开。

起不来先看 [09 部署运维的「常见问题」](docs/09-部署运维.md#常见问题本地起不来先看这里)：端口冲突、Flyway 校验失败、缺 FFmpeg 导致「待转码」、后台登录被锁，都有对应处理。

## 演示片段是怎么来的

`scripts/seed_media.sh` 拿 `web-h5/public/covers/*.jpg` 里的自制封面，用 FFmpeg 做「三段运镜（推近 → 保持 → 拉远）+ 片头剧名卡 + 底部剧名/集号 + 片尾未完待续」的 30 秒竖屏短片（720×1280，约 760KB），再当成真实素材走一遍完整链路：
取后台上传票据 → 直传对象存储 → 登记转码 → 转码 Worker 切片成多码率 HLS → 剧集置为「就绪」。

也就是说，**你看到的播放不是前端假播放，是真实转码产物在 HLS 播放器里播**。

**演示素材说明**：6 部剧的剧名、简介、封面与片段全部虚构——封面是 AI 生成的插画，片段由封面合成，仓库里没有任何真实影视内容。也不接受任何人提交真实片源，理由写在 [CONTRIBUTING.md](CONTRIBUTING.md)。

片源和封面是两条线：`scripts/seed_media.sh` 管视频，`scripts/seed_covers.sh` 管封面。封面必须单独灌一次——H5 有 `/covers/<剧id>.jpg` 本地兜底图，看着像有封面；后台没有兜底，`cover_key` 空着就是一列首字方块。`scripts/seed_all.sh` 已把两步串起来。

想换成自己的素材，不用改代码：

```bash
YC_SEED_COVER_DIR=/path/to/covers ./scripts/seed_media.sh        # 目录里放 <剧id>.jpg
YC_SEED_FONT=/path/to/font.ttf ./scripts/seed_media.sh           # 指定中文字体
YC_SEED_CLIP_SECS=45 YC_SEED_CLIP_CRF=22 ./scripts/seed_media.sh # 时长与画质
YC_SEED_CLIP_SECS=8 ./scripts/seed_media.sh                      # 只想快速跑通链路
```

## 能做什么

**观众端（H5，竖屏）**

- 首页推荐 / 分类筛选 / 搜索（带最近搜索历史），剧场、榜单、我的
- 剧集详情、选集、**单窗口播放器**（同一窗口切集，不做上下滑信息流）
- 免费集直接看，付费集金币解锁；金币不足走充值（当前 Mock 渠道）
- 观看进度自动保存：首页「继续观看」、详情页续播按钮与选集进度标记、播完推荐下一部
- 观看历史与追剧收藏（历史支持分页加载）
- 未成年人提示、协议与隐私同意、自助注销

**运营后台**

- 剧与集管理：建剧、传集、定价、上下架状态机
- 订单与流水查询、对账补跑与差异比对
- 数据看板：充值、解锁、新增用户、播放次数与完播率、热剧榜
- 单剧洞察：区间概览、每日趋势、分集到达率与流失标注
- 付费墙转化漏斗：详情→播放→看到付费墙→点解锁→解锁→充值，严格交集口径
- 用户分群：累计充值档位与付费行为群（含「充值未消费」），看收入集中度与余额沉淀
- 播放明细查询与导出、操作日志、账号与角色管理

**系统（无界面）**

- 转码 Worker：拉任务、FFmpeg 切片、失败重试、超时强杀
- 播放地址签发：短期签名 URL，防直链盗播
- 定时任务：订单超时关单、对账、计数落库、分区自愈、清理

## 架构

```mermaid
flowchart LR
  subgraph client["客户端"]
    H5["观众端 H5<br/>Vue 3 + Vite :5173"]
    AD["运营后台<br/>Vue 3 + Element Plus :5174"]
  end
  H5 --> API
  AD --> API
  API["后端<br/>Spring Boot 3.5 模块化单体 :8080"]
  API --> DB[("MySQL 8<br/>业务真相源")]
  API --> RD[("Redis 7<br/>缓存 / 限流 / 计数")]
  API --> S3[("RustFS / S3<br/>源片 + HLS 产物")]
  W["转码 Worker<br/>FFmpeg"] --> S3
  W --> DB
  API -. 登记转码任务 .-> DB
```

后端的边界很硬：`api`（接口层）/ `domain`（领域服务）/ `infra`（存储、转码、缓存）/ `admin`（运营侧）。换存储只改 `infra` 的 S3 adapter，换支付渠道只加一个 adapter，业务代码不动。

## 技术栈与取舍

| 层 | 选择 | 关键理由 |
| --- | --- | --- |
| 后端 | Spring Boot 3.5 · JDK 21 · MyBatis-Plus | 模块化单体：单人可维护，不付微服务的运维成本 |
| 数据库 | MySQL 8 + Flyway | 唯一业务真相源，表结构版本化 |
| 缓存 | Redis 7 | 缓存、限流、播放计数去重 |
| 对象存储 | RustFS（本地）/ 任意 S3 兼容 | 用 AWS SDK v2，厂商中立；**不选 MinIO**：社区版控制台被削、镜像不可拉 |
| 视频 | 多码率 HLS + FFmpeg | MP4 直出无法自适应码率且源文件可被直接下载 |
| 前端 | Vue 3.5 · Vite · hls.js · Element Plus | H5 与后台共用一套栈，一个人维护得动 |

被否掉的方案、以及为什么否，都写在 [01 技术栈](docs/01-技术栈.md) 与 [docs/adr/](docs/adr/) 里——包括微服务、MongoDB、Flutter、自研播放器、前端 monorepo、Taro 一套代码出双端。

## 工程质量

| 项 | 现状 |
| --- | --- |
| 后端测试 | 489 条：集成测试按 `-Dyc.it.*` 门控，`check.sh --full` 与 CI 全跑、0 失败 |
| 前端测试 | H5 300 条（37 文件）、后台 220 条（31 文件），组件按「设计 → 开发 → 测试 → 验收」推进 |
| 接口冒烟 | `scripts/smoke.sh` 34 项，覆盖登录、播放鉴权、令牌隔离、对账鉴权 |
| 端到端 | `scripts/e2e.sh` 三条跨端链路（观众解锁 / 后台建内容到观众端 / 能力位差异），Playwright 1.66，整套约 30 秒 |
| 静态检查 | ESLint + `vue-tsc` 零错误，两前端构建通过 |
| 接口文档 | OpenAPI 3.1 自动导出到 [docs/openapi.json](docs/openapi.json)（65 条路径 / 71 个操作），[文档站可直接浏览](https://limengcanyu.github.io/yichen-drama/api.html)，本地开 Swagger UI 可试调用 |
| 文档 | 15 份编号文档 + 每个组件一份设计稿，索引与内链由 `scripts/check_docs.py` 校验（CI 里跑） |
| 代码复查 | 上线前两轮复查共修 14 项，逐条记录在 [docs/audit/](docs/audit/) |

CI 五个 job：文档索引校验、后端全量测试（489 条，含跑真库/真 Redis/真对象存储的集成测试）、观众端与后台各自的 lint + 单测 + 构建、以及跑真浏览器过三条跨端链路的 E2E。CI 绿就是真实链路可用，不只是单测过。

## 仓库结构

```
yichen-drama/
├── server/          Spring Boot 后端（api / domain / infra / admin / common）
├── web-h5/          观众端 H5
├── web-admin/       运营后台
├── deploy/          docker-compose、Dockerfile、环境变量样例
├── e2e/             Playwright 跨端链路测试（独立工程，不进前端构建）
├── scripts/         dev.sh 一键启动、演示数据与封面、检查脚本
├── docs/            编号文档、组件设计稿、ADR、审核报告、截图；openapi.json 是接口全貌；index.html 是文档站入口
└── TESTING.md       测试范式与用例清单
```

## 文档

文档可以按网页读：**[limengcanyu.github.io/yichen-drama](https://limengcanyu.github.io/yichen-drama/)**（左侧导航 + 搜索，源码仍在本仓库 `docs/` 下，直接改 Markdown 即可）；接口全貌另有 **[接口文档页](https://limengcanyu.github.io/yichen-drama/api.html)**，按观众端/后台分组，不用起后端。

![文档站](docs/images/docs-site.jpg)

| 文档 | 职责 |
| --- | --- |
| [00 系统介绍](docs/00-系统介绍.md) | 一页纸：给非技术读者，讲清产品与进度 |
| [01 技术栈](docs/01-技术栈.md) | 选型、版本锁定、被否方案 |
| [02 系统架构](docs/02-系统架构.md) | 分层、模块边界、关键时序 |
| [03 项目结构](docs/03-项目结构.md) | 目录树、包约定、新增组件落位规则 |
| [04 数据库设计](docs/04-数据库设计.md) | 表结构、索引、数据字典 |
| [05 接口规范](docs/05-接口规范.md) | 响应体、错误码、鉴权、幂等 |
| [06 业务规则](docs/06-业务规则.md) | 金币、解锁、免费集、状态机、对账 |
| [07 代码规范](docs/07-代码规范.md) | 分层职责、命名、异常、事务、Git |
| [08 测试规范](docs/08-测试规范.md) | 测试分层、用例要求、本地回归 |
| [09 部署运维](docs/09-部署运维.md) | 环境变量、容器化、发布回滚 |
| [10 开发规划](docs/10-开发规划.md) | 迭代路线与验收标准 |
| [11 安全与合规](docs/11-安全与合规.md) | 鉴权、限流、加密、隐私 |
| [12 命名规范](docs/12-命名规范.md) | 包名、表名、key、术语唯一口径 |
| [13 上线检查清单](docs/13-上线检查清单.md) | 真上线时的资质、密钥、演练、回滚 |
| [14 项目状态](docs/14-项目状态.md) | 一页纸：做到哪一步、规模多大、哪里还没做 |
| [design/](docs/design/README.md) | 每个组件一份设计稿 |
| [adr/](docs/adr/) | 架构决策记录，一页一条 |
| [audit/](docs/audit/) | 阶段性项目审核报告 |
| [CHANGELOG.md](CHANGELOG.md) | 每个组件的验收说明与踩坑记录 |

## 这个项目不做什么

- **不真正上线**：这是开源工程，不做备案、CDN 商用、真实支付商户号接入。真上线要补的东西列在 [13 上线检查清单](docs/13-上线检查清单.md)，但默认不执行。
- **不做 UGC**：没有评论、弹幕、用户投稿，避开整块内容审核义务。
- **暂不做 Android / iOS 原生端**：见 [ADR-0004](docs/adr/)，首版只交付 H5；等 H5 功能稳定再谈。
- **不放真实片源**：仓库里的剧、封面、视频全部自制。

## 许可

[MIT](LICENSE)。商用、二次开发都行，保留版权声明即可。

想改点什么？先看 [CONTRIBUTING.md](CONTRIBUTING.md)：一条命令跑起来、提交前跑哪条检查、哪些改动不收。