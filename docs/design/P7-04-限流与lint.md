# P7-04 接口级限流与前端 lint 进 CI

- 状态：已完成（2026-12-12）
- 前置：P6-07 密钥校验（`SecretGuards`）、P7-01/P7-02/P7-03 前端页面
- 来源：`docs/audit/2026-12-12-项目审核.md` 的 B-01（接口级限流）、B-02（ESLint 与 lint 进 CI）
- 不含：B-03（CI 接 Testcontainers）、B-05（封面 WebP）

## 一、要解决的问题

1. **除了短信与后台登录，所有接口都没有频控**。验证码有 60 秒间隔、后台登录有失败锁定，但 `GET /content/dramas`、`POST /playback/progress`、`POST /user/favorites` 这类接口可以被脚本无限打：既能耗 Redis 与 MySQL，也能刷热度、刷播放记录。上线前必须有兜底。
2. **CI 只跑构建，不跑前端测试，也没有 lint**。`ci.yml` 里 web job 只有 `npm ci && npm run build`，H5 的 118 条单测和后台的 73 条在 CI 里完全不执行；也没有任何静态检查，风格问题只能靠人眼。

## 二、关键决策

| 编号 | 议题 | 结论 | 理由 |
| --- | --- | --- | --- |
| D-01 | 用什么实现 | Spring `HandlerInterceptor` + Redis 固定窗口 | 已有 Redis；不引 Sentinel/Gateway（单机单体，多引一个中间件不划算）。用 Interceptor 而不是 Filter，是因为它排在 `JwtAuthFilter` 之后，能拿到 `UserContext` 按 uid 计数 |
| D-02 | 计数粒度 | **接口级**：每个规范化路径独立计数 | 「一分钟 300 次」如果全站共享，一个刷接口的就能把正常用户的读接口打挂；按接口独立，互不牵连 |
| D-03 | 身份 | 已登录按 `uid`，匿名按 `ip` | 登录用户共享出口 IP（小区、校园网）会互相误伤；匿名没有 uid 只能按 IP |
| D-04 | 分档 | 读 300/分、写 60/分、敏感 20/分 | 读接口（列表、详情、榜单）频次天然高；写接口（追剧、解锁）低一个量级；登录/验证码最敏感。三档够用，不做复杂配额 |
| D-05 | 怎么判定「敏感」 | 路径前缀 `/api/v1/auth/`、`/api/v1/admin/auth/login` | 这两处是撞库与短信轰炸的入口，业务层频控之外再兜一层 IP 限流 |
| D-06 | 路径规范化 | 数字段替换成 `{id}` | `/dramas/9301` 与 `/dramas/9302` 算同一个接口，否则翻页就能绕过 |
| D-07 | 窗口实现 | 固定窗口（`INCR` + 首次 `EXPIRE 70s`） | 滑动窗口要多存 N 个 key；固定窗口边界有 2 倍突发，但配 300/分 的量级完全可以接受 |
| D-08 | Redis 挂掉怎么办 | **fail-open**：放行 + warn 日志 | 限流是保护措施，不能变成新的故障点。与 `AdminLoginThrottle` 的既有约定一致 |
| D-09 | 本地与测试 | `local` 开但阈值放大到 10 万；限流用例用 properties 覆盖成小阈值 | 集成测试全部从 `127.0.0.1` 来，共享一个 IP，用小阈值会互相打挂 |
| D-10 | 超限返回 | `429` + 错误码 `10002`（已有 `RATE_LIMITED`） | 不新增错误码；前端已有 429 的通用文案 |
| D-11 | 注解覆盖 | 提供 `@RateLimit(permits, windowSeconds, name)`，方法级优先于分档 | 少数接口需要单独配（如进度上报 1 次/秒级、对账补跑要严控），不做全局细分表 |
| D-12 | ESLint 版本与规则 | ESLint 9 + `typescript-eslint` + `eslint-plugin-vue` 官方 flat 推荐集，先允许 warning | 现有代码量不小，一次性上严格规则会产出几百条噪声；先保证「推荐集 0 error」，再按需收紧 |
| D-13 | lint 覆盖范围 | 两个前端的 `src`，`dist`、`node_modules`、`public` 排除 | 只检查手写代码 |
| D-14 | CI 怎么改 | web job 加 `npm run lint` 与 `npm test`，放在 build 之前 | 后端 CI 已跑 `verify`，前端补齐同等待遇；lint/test 放前面能失败早停 |

## 三、实现

### 后端（`common/ratelimit`）

- `RateLimitProperties`：`enabled`、`default-per-minute`、`write-per-minute`、`sensitive-per-minute`、`trust-proxy`。
- `RateLimitRules`（纯函数，好测）：路径规范化、身份键（uid/ip）、分档判定、Redis key 拼装、客户端 IP 取值（`trust-proxy` 时取 `X-Forwarded-For` 第一段）。
- `RateLimiter`：`tryAcquire(key, permits, windowSeconds)` → `{allowed, remaining, retryAfter}`；Redis 异常 fail-open。
- `RateLimitInterceptor` + `@RateLimit` 注解：`preHandle` 里取注解 → 否则按分档 → 调 `RateLimiter`，超限抛 `BizException(RATE_LIMITED)`。
- `WebMvcConfig` 注册：`/api/**`，`order` 排在登录拦截器之前（未登录请求也要限流）。

### 前端（`web-h5`、`web-admin`）

- 各加 `eslint.config.js`（flat）+ `"lint": "eslint ."` 脚本 + devDependencies。
- `web-admin` 补 `package-lock.json`。
- H5 `api/http.ts` 对 10002/429 的文案确认（已有通用 message 透传，无需改）。

### CI

`.github/workflows/ci.yml` 的 web job 加两步：`npm run lint`、`npm test`（`npm ci` 之后、`build` 之前，失败即止）。

## 四、测试

| 用例 | 类型 | 断言 |
| --- | --- | --- |
| 路径规范化 | 单元 | `/api/v1/content/dramas/9301` → `/api/v1/content/dramas/{id}`；`/orders/20261212` 同样归一 |
| 分档判定 | 单元 | GET → read；POST/PUT/DELETE/PATCH → write；`/api/v1/auth/login` → sensitive |
| 身份键 | 单元 | 有 uid 用 `uid:x`；无 uid 用 `ip:127.0.0.1` |
| 代理头 | 单元 | `trust-proxy=true` 取 `X-Forwarded-For` 首段并 trim；`false` 忽略该头 |
| 注解优先 | 单元 | `@RateLimit(permits=5)` 覆盖默认档 |
| key 拼装 | 单元 | 含身份、桶名、路径、窗口序号；窗口序号随时间变化 |
| 超限 429 | 集成 | 阈值 2/分：第 3 次 429 + code 10002 |
| 接口隔离 | 集成 | 打满 `/content/dramas` 后 `/content/rankings` 仍 200 |
| 开关关闭 | 集成 | `enabled=false` 时连续 5 次全 200 |
| 用户隔离 | 集成 | 两个不同 token 各自独立计数 |
| 前端 lint | 命令 | `npm run lint` 两个项目 0 error |
| 前端测试进 CI | 配置 | `ci.yml` 含 `npm test` 步骤 |

## 五、不做

- 分布式多实例的精确配额（固定窗口在 Redis 上本身就是共享的，够用）。
- 按用户等级/接口重要性的配额矩阵。
- 限流埋点与看板（后面接 Prometheus 时一起做）。
- 前端 ESLint 的自动修复批量提交（`--fix` 会改动大量文件，单独一轮做）。
- Prettier（当前没有格式化约定，先不引，避免与 lint 打架）。

## 六、验收记录（2026-12-12）

单测 `RateLimitRulesTest` 9 条；集成测试 `RateLimitIntegrationTest` 4 条（真 Redis，`-Dyc.it.redis=true`）全绿：

| 用例 | 结果 |
| --- | --- |
| 超阈值 | 阈值 2/分，第 3 次 `429` + `{"code":10002,"message":"请求太频繁，请 40 秒后再试"}` |
| 接口隔离 | `/content/dramas` 打满后 `/content/rankings` 仍 200 |
| id 归一 | `/dramas/900001`、`/900002` 共享计数，第 3 个不同 id 也被拦 |
| uid 隔离 | 两个 token 各自计数，A 打满不影响 B |

真实后端实测：重启 8080 后 `yc:v1:rate:*` 键正常写入（`yc:v1:rate:ip:0:0:0:0:0:0:0:1:read:/api/v1/content/dramas:{窗口}`）；手工把窗口计数推到阈值，`curl` 返回上面那条 429，删键后恢复正常。

lint 实测：

| 项 | 结果 |
| --- | --- |
| H5 `npm run lint` | 0 error / 0 warning（修了 4 处：`env.d.ts` 空对象类型、`useSearch.test.ts` 未用参数、`PlayView.vue` 的 `isLast` 死代码、模板换行） |
| 后台 `npm run lint` | 0 error（修了 3 处：`EpisodeTable.vue` 的 `props` 未用、`DramaListView.vue` 的 `useRoute` 未用、`env.d.ts` 同上） |
| `check.sh` | 已把两个前端的 lint 加进去，本地一键回归覆盖 |

回归：后端 356 跑 / 201 跳过 / 0 失败（新增 9 单测 + 4 集成被门控跳过）；H5 118；后台 73；冒烟 34。

踩坑：

1. **固定窗口的边界会让用例偶发失败**。第一次跑集成测试，「第 3 次应该 429」拿到 200——三次请求刚好跨过了分钟边界。用例里加了 `awaitFreshWindow()`：距窗口结束不足 6 秒就先等过去。
2. **集成测试全部来自 127.0.0.1**。local profile 的阈值必须放大到 10 万，否则 356 条后端用例会互相把额度打满；限流本身的正确性用 properties 覆盖成 2/分 单独验证。
3. **CI 的 web job 之前只跑 build**。前后端的测试在 CI 里一条都没执行过——这次把 lint 与 test 插在 build 前面，失败早停。