# 测试记录

范式与红线见 [docs/08-测试规范](docs/08-测试规范.md)，本文只记录当前状态与用例清单。

## 环境

- JDK 25 运行时，编译目标 release 21（与本机一致，CI 用 21）
- 单测不依赖数据库与容器，`./mvnw test` 可直接跑
- 集成测试用系统属性门控（`yc.it.storage` / `yc.it.transcode` / `yc.it.db` / `yc.it.worker` / `yc.it.play` / `yc.it.redis` / `yc.it.auth`），本地默认跳过、`check.sh --full` 全开；**CI 也全开**（compose 起真库真存储后跑，见 `.github/workflows/ci.yml`）
- 测试 JVM 固定 `-Duser.timezone=Asia/Shanghai`（pom 的 surefire 配置 + `TZ` 环境变量）。MySQL 会话是 `+08:00`、生产镜像也是 `+08:00`，而 CI runner 默认 UTC；不对齐时 Java 写入的 `created_at`/`expire_at` 比库里的 `NOW()` 少 8 小时，订单超时与流水排序用例会假红。`TimeZoneGuardTest` 守着这条约束
- 播放网关用例起真实端口（流式切片在 MockMvc 下取不到字节）
- **集成测试不依赖演示数据**：用例自己造数据（如 `SearchIntegrationTest` 每个用例前按 id 补齐 9301/9302），因为库里还有测试会整表清空，执行顺序不能当契约。实测把库清到 0 行再跑全门控，403 条仍全绿——所以 CI 只用 `dev.sh --no-web --no-seed` 起后端验证「空库上迁移能跑通」，不灌演示数据
- **测试默认关后台 Worker**：pom 的 surefire 给所有测试加 `yichen.drama.transcode.enabled=false`。`@Scheduled` 线程会跟着被缓存的 Spring 上下文活到下一个测试类，把别人的待处理任务抢走；只有 `TranscodeWorkerIntegrationTest` 在类上显式打开，并加 `@DirtiesContext(AFTER_CLASS)` 跑完就关上下文
- 本机 ffmpeg 由静态包安装于 `/usr/local/bin/ffmpeg`（v9.1，含 libx264 与 aac）
- 前端单测用 Vitest + jsdom，只覆盖纯逻辑（组合式函数、store），不测样式与真实播放：`cd web-h5 && npm test`

## 一键回归

```
./scripts/check.sh          # 文档自检 + 后端默认全量 + H5/后台的类型检查、单测、生产构建
./scripts/check.sh --full   # 再加七组门控，跑完自动灌回演示数据并重生成数据字典
```

提交前跑默认档；动过数据库、媒体、登录相关代码再跑 `--full`。集成测试会清空 `category`/`drama`/`episode`，`--full` 已把重灌与数据字典更新串进去，不用再手动记。

第一步的 `python3 scripts/check_docs.py` 查三件事：`docs/design/` 下每份设计稿是否都登记在索引页、索引与 README/CHANGELOG/TESTING 的相对链接是否还指向真实文件、设计稿有没有缺状态行。纯文档改动也跑它，10 毫秒，CI 里同样是独立一步。

## 接口冒烟

```
./scripts/smoke.sh    # 后端已在 8080 跑起来时执行，跑一遍真实主链路
```

覆盖 34 项：匿名播免费集、随机手机号注册登录、分类/剧列表/剧详情、上报进度、追剧幂等、新人 60 金币、解锁扣 30、重复解锁不扣、下单 → Mock 支付 → 余额 1830、后台登录与 `/me`、后台剧列表与详情、观众令牌与后台令牌双向隔离、对账接口无密钥 403。

每次用随机手机号，可反复执行、不干扰已有账号；后端未起或演示数据缺失会直接给出提示。接口冒烟只读加少量自建数据，不动别人的剧与余额。

## 当前用例清单

| 用例 | 层级 | 覆盖点 | 文件 |
| --- | --- | --- | --- |
| `数字段归一成占位符` | 单元 | 翻页换 id 不能绕过限流 | `RateLimitRulesTest` |
| `分档_登录与发码算敏感` | 单元 | 敏感档判定 | `RateLimitRulesTest` |
| `分档_refresh与logout仍算写档` | 单元 | 共享 IP 下不挤占敏感档 | `RateLimitRulesTest` |
| `分档_读与写` | 单元 | GET/HEAD 读、写方法写 | `RateLimitRulesTest` |
| `身份_登录用uid_匿名用ip` | 单元 | 身份键选择 | `RateLimitRulesTest` |
| `客户端IP_信任代理时取首段` | 单元 | XFF 首段 / 忽略伪造头 | `RateLimitRulesTest` |
| `客户端IP_代理头为空时回落remoteAddr` | 单元 | 代理头为空回落 | `RateLimitRulesTest` |
| `窗口序号与重试秒数` | 单元 | 窗口计算与非法窗口兜底 | `RateLimitRulesTest` |
| `key拼装含身份桶名路径与窗口` | 单元 | Redis key 格式 | `RateLimitRulesTest` |
| `超过阈值返回 429 与 10002` | 集成 | 真 Redis 打满额度 | `RateLimitIntegrationTest` |
| `按接口隔离` | 集成 | 一个接口打满不影响另一个 | `RateLimitIntegrationTest` |
| `路径里的 id 归一` | 集成 | 换 id 同样被拦 | `RateLimitIntegrationTest` |
| `登录用户按 uid 计数` | 集成 | 两个 token 互不影响 | `RateLimitIntegrationTest` |
| `ok_shouldCarryDataAndZeroCode` | 单元 | 成功响应结构 | `ResultTest` |
| `fail_shouldNotCarryData` | 单元 | 失败响应不泄露数据 | `ResultTest` |
| `info_shouldReturnUnifiedResult` | 接口 | 统一响应体字段 | `SystemControllerTest` |
| `bizException_shouldMapToErrorCodeStatus` | 接口 | 业务异常 → HTTP 状态与业务码 | `SystemControllerTest` |
| `presignPut_shouldCarrySignatureAndTtl` | 单元 | 上传地址签名与有效期 | `S3StorageTest` |
| `presignGet_shouldCarrySignatureAndTtl` | 单元 | 下载地址签名与有效期 | `S3StorageTest` |
| `presign_shouldRejectTtlOverSevenDays` | 单元 | SigV4 7 天上限 | `S3StorageTest` |
| `presign_shouldRejectNegativeTtl` | 单元 | 非法有效期 | `S3StorageTest` |
| `keys_shouldUseIdOnly` | 单元 | key 只含 ID 与编号 | `StorageKeyTest` |
| `hls_shouldRejectUnknownProfile` | 单元 | 清晰度档白名单 | `StorageKeyTest` |
| `keys_shouldRejectIllegalInput` | 单元 | 非法扩展名、非法集号 | `StorageKeyTest` |
| `presignedRoundTrip_shouldWork` | 集成（需 RustFS） | 签 PUT → 上传 → head → 签 GET → 读回 → 删除 | `S3StorageIntegrationTest` |
| `presignPut_shouldRejectWrongContentType` | 集成（需 RustFS） | Content-Type 与签名绑定 | `S3StorageIntegrationTest` |
| `of_shouldResolveKnownProfiles` / `require_shouldRejectUnknownProfile` | 单元 | 清晰度档解析与白名单 | `ProfileTest` |
| `bandwidth_shouldExceedBitrateSum` | 单元 | 声明带宽高于码率之和 | `ProfileTest` |
| `shouldAllowExpectedTransitions` / `shouldRejectIllegalTransitions` | 单元 | 任务状态机合法与非法迁移 | `TranscodeStatusTest` |
| `retryPolicy_shouldStopAtMaxRetry` / `retryPolicy_shouldRejectNegativeMax` | 单元 | 重试上限与非法配置 | `TranscodeStatusTest` |
| `hlsCommand_shouldContainExpectedArgs` / `hlsCommand_shouldUseAbsolutePaths` | 单元 | ffmpeg 参数与绝对路径 | `FfmpegCommandTest` |
| `masterPlaylist_shouldListAllProfilesInOrder` / `masterPlaylist_shouldWorkWithSingleProfile` | 单元 | master 列表结构与档位顺序 | `MasterPlaylistTest` |
| `transcodeAndUpload_shouldProducePlayableHls` | 集成（需 RustFS + ffmpeg） | 造样片 → 转码 → 上传 → master 与分片可读回 | `HlsTranscodeIntegrationTest` |
| `claimNext_shouldNotHandSameTaskToTwoWorkers` | 集成（需 MySQL） | 两个线程并发抢占不重复 | `TranscodeTaskClaimIntegrationTest` |
| `claimNext_shouldReturnNullWhenEmpty` | 集成（需 MySQL） | 空队列返回 null | `TranscodeTaskClaimIntegrationTest` |
| `markFailed_shouldRequeueThenFail` | 集成（需 MySQL） | 重试回队列→次数用尽终结 | `TranscodeTaskClaimIntegrationTest` |
| `markSuccess_shouldRemoveTaskFromQueue` | 集成（需 MySQL） | 成功后不再被抢占 | `TranscodeTaskClaimIntegrationTest` |
| `worker_shouldTranscodeQueuedTask` | 集成（需 MySQL + RustFS + ffmpeg） | 落任务 → Worker 自动转码上传 → 置成功、临时文件清理 | `TranscodeWorkerIntegrationTest` |
| `issueThenVerify_shouldPass` / `verify_shouldRejectWhenBindingMismatch` | 单元 | 播放凭证签发-校验、绑定剧目与集号 | `PlayTokenServiceTest` |
| `verify_shouldRejectExpired` / `verify_shouldRejectTampered` / `verify_shouldRejectOtherSecret` | 单元 | 过期、篡改、换密钥一律拒绝 | `PlayTokenServiceTest` |
| `rewriteMaster_shouldRewriteUrisOnly` / `rewriteMedia_shouldRewriteSegments` | 单元 | 清单只改 URI 行，标签原样 | `PlaylistRewriterTest` |
| `parseProfiles_shouldFollowPlaylistOrder` / `rewrite_shouldTolerateEmpty` / `rewrite_shouldNotLeakStoragePath` | 单元 | 档位解析、空清单、不泄露存储地址 | `PlaylistRewriterTest` |
| `playChain_shouldServeRewrittenPlaylistsAndSegments` | 集成（需 RustFS + ffmpeg） | 播放信息 → master → index → 首个切片逐层 200 | `PlayGatewayIntegrationTest` |
| `gateway_shouldRejectBadToken` | 集成（需 RustFS + ffmpeg） | 伪造/换集 token 返回 403 + 50003 | `PlayGatewayIntegrationTest` |
| `info_shouldReportTranscodingWhenMasterMissing` | 集成 | 未转码返回 409 + 50001 | `PlayGatewayIntegrationTest` |
| `of_shouldKeepValidInput` / `of_shouldClampOutOfRange` / `of_shouldFallbackUnknownSort` | 单元 | 分页夹取与排序白名单 | `PageParamsTest` |
| `categories_shouldOrderBySort` | 集成（需 MySQL） | 分类按 sort 升序 | `ContentQueryIntegrationTest` |
| `listDramas_shouldHideDraftAndSortByHot` / `listDramas_shouldSortByPublishedAt` / `listDramas_shouldClampSize` | 集成（需 MySQL） | 只出上线剧、hot/new 排序、size 夹取 | `ContentQueryIntegrationTest` |
| `dramaDetail_shouldOnlyExposeReadyEpisodes` | 集成（需 MySQL） | 详情只含可播集 | `ContentQueryIntegrationTest` |
| `dramaDetail_shouldHideDraft` / `dramaDetail_shouldReturn30001ForMissing` | 集成（需 MySQL） | 草稿与不存在同码 30001 | `ContentQueryIntegrationTest` |
| `rankings_shouldOrderByHotScoreWithContinuousRank` | 集成（需 MySQL） | 热播榜按 hot_score 降序、名次 1..n 连续、草稿不进榜、标题由后端给 | `ContentQueryIntegrationTest` |
| `rankings_shouldSortNewAndFallbackToHot` | 集成（需 MySQL） | 新剧榜按 published_at 倒序；`type` 非法回落热播榜 | `ContentQueryIntegrationTest` |
| `rankings_shouldClampLimit` | 集成（需 MySQL） | `limit=100` 夹到 20、`limit=1` 只回 1 条且名次仍为 1 | `ContentQueryIntegrationTest` |
| `theater_shouldGroupByCategoryAndSkipEmpty` | 集成（需 MySQL） | 按分类归组、分类内按 hot_score 降序、只有草稿的分类不出现 | `ContentQueryIntegrationTest` |
| `theater_shouldClampPerCategory` | 集成（需 MySQL） | `perCategory=99` 夹到 12；`perCategory=1` 只回 1 部但 `total` 仍是分类总数 | `ContentQueryIntegrationTest` |
| `invalidFallsBackToHot` / `acceptsNew` / `keysAndTitles` | 单元 | 空值/非法值/大小写回落热播榜；key 与中文标题成对 | `RankingTypeTest` |

| `issueAccessThenParse` / `accessAndRefreshAreNotInterchangeable` | 单元 | 签发往返、access/refresh 不可互换 | `JwtProviderTest` |
| `invalidTokensAreRejected` / `expiredToken` | 单元 | 篡改、换密钥、过期一律 20002；空令牌 20001 | `JwtProviderTest` |
| `rejectShortSecret` / `acceptEnoughBytes` / `rejectPlaceholderOutsideLocal` / `acceptPlaceholderInLocal` | 单元 | 密钥短于 32 字节启动失败（按 UTF-8 字节算）；非 local 拒占位值，local 放行 | `AuthConfigTest` |
| `shortSecretRejected` / `placeholderRejectedOutsideLocal` / `placeholderAcceptedInLocal` / `validSecretPasses` | 单元 | 播放签名密钥非 local 要求 ≥32 字节且非占位 | `PlayConfigTest` |
| `placeholderCallbackSecretRejected` / `mockPayRejectedOutsideLocal` / `mockPayAllowedInLocal` / `validCallbackSecretPasses` | 单元 | 支付回调密钥占位拒绝启动；非 local 关不掉 Mock 也拒绝启动 | `PayConfigTest` |
| `localIsDetected` / `devIsNotLocal` / `emptyAlwaysRejected` / `placeholderMarkersCaseInsensitive` / `shortBytesRejected` / `nullAllowedInLocal` | 单元 | 环境判定；空值任何环境都拒；占位词大小写不敏感；按字节算长度 | `SecretGuardsTest` |
| `acceptValid` / `rejectInvalid` / `maskAndNickname` | 单元 | 手机号校验、脱敏、默认昵称 | `PhoneNumbersTest` |
| `issueThenVerifyOnce` | 集成（需 Redis） | 验证码 6 位、校验后立即作废 | `SmsCodeServiceIntegrationTest` |
| `rateLimitedWithinInterval` / `dailyLimit` | 集成（需 Redis） | 60 秒频控与日上限 | `SmsCodeServiceIntegrationTest` |
| `lockAfterTooManyFailures` / `verifyWithoutIssue` | 集成（需 Redis） | 错 5 次锁 10 分钟；没发码直接按失效 | `SmsCodeServiceIntegrationTest` |
| `loginRefreshRotate` | 集成（需 MySQL+Redis） | 发码→登录自动注册→`/me`→refresh 轮换→旧 refresh 20002 | `AuthFlowIntegrationTest` |
| `meWithoutToken` / `refreshTokenCannotCallMe` | 集成（需 MySQL+Redis） | 未登录 401/20001；refresh 冒充 access 被拒 | `AuthFlowIntegrationTest` |
| `wrongCodeThenReuse` / `bannedUser` / `logoutRevokesRefresh` / `invalidPhone` | 集成（需 MySQL+Redis） | 错码 20003、封禁 403/20004、退出撤销 refresh、手机号 10001 | `AuthFlowIntegrationTest` |

| `dramaChecks` / `episodeChecks` | 单元 | 剧不存在/草稿/下线同码 30001；集不存在 30003、下架 30004、未就绪 50001 | `PlayAccessServiceTest` |
| `freeEpisodeUnlocked` / `paidEpisodeLocked` / `paidEpisodeUnlockedByPolicy` / `uidPassedToPolicy` | 单元 | 免费集放行、付费集锁定带价、P4 策略放行、uid 透传 | `PlayAccessServiceTest` |
| `paidEpisode_shouldRequireLoginWhenAnonymous` / `paidEpisode_shouldReportLockedWhenLoggedIn` | 集成（需 MySQL） | 付费集匿名 401/20001；已登录 200+locked 且无任何凭证 | `PlayGatewayIntegrationTest` |
| `episodeStateChecks` / `readyEpisodeWithoutMaster` | 集成（需 MySQL） | 30003 / 30004 / 50001（待转码与产物缺失） | `PlayGatewayIntegrationTest` |

| `advances` / `neverGoesBack` / `clamps` / `unknownDuration` / `finished` / `resume` | 单元 | 进度只前进、夹取、时长为 0 兜底、90% 完播、看完归零续播 | `ProgressRulesTest` |
| `reportNeverGoesBack` / `finishedResetsResume` / `resumeKeepsPosition` | 集成（需 MySQL） | 上报落库、再报更小值不回退、完播后续播归零 | `PlaybackIntegrationTest` |
| `historyListsRecent` | 集成（需 MySQL） | 历史倒序、标题与百分比、最近观看时间 | `PlaybackIntegrationTest` |
| `anonymousRejected` / `lockedEpisodeRejected` / `invalidEpisode` | 集成（需 MySQL） | 未登录 401、未解锁 403/30005、集号不存在 30003、待转码 50001 | `PlaybackIntegrationTest` |
| `isFinishedIgnoresHistory` | 单元 | 单次完播判定只看本次位置，999 秒夹到时长、时长 0 不算完播 | `ProgressRulesTest` |
| `nameAndBound` / `parse` / `missingAhead` / `expired` | 单元 | 分区名与上界跨年、脏名返回空、缺哪些未来分区、过期分区边界（保留 N 个月历史 + 当月）、pmax 永不删 | `PlayLogPartitionRulesTest` |
| `roundTrip` / `startedAtUsesShanghai` / `dirtyValues` | 单元 | 会话值编解码、按上海时区还原、脏值当没有会话 | `PlaySessionTest` |
| `firstReportOpensSession` / `secondReportMerges` | 集成（需 MySQL + Redis） | 首次上报落一行且会话键带 30 分钟 TTL；连续上报合并同一行、位置取最大不回退 | `PlayLogIntegrationTest` |
| `finishedEndsSession` | 集成（需 MySQL + Redis） | 完播后删会话键，再看不继承完播标记与位置，新开一行 | `PlayLogIntegrationTest` |
| `separateUsersAndEpisodes` / `hitsCurrentPartition` | 集成（需 MySQL） | 用户与集互不串行；当月会话落在当月分区而非 pmax | `PlayLogIntegrationTest` |
| `dashboardUsesSessions` / `rejectedReportWritesNothing` | 集成（需 MySQL） | 看板播放次数按会话、播放集数按用户×集；被拒的上报不写明细 | `PlayLogIntegrationTest` |
| `maintainIsIdempotent` / `recreatesMissingFuturePartition` | 集成（需 MySQL，会改表结构） | 分区维护幂等；缺的未来分区能从 pmax 拆回来 | `PlayLogPartitionJobTest` |
| `health` | 单元 | 三条件合取：分区齐全且 pmax 空 → 健康；pmax 有数据 → 不健康；pmax 缺失 → 不健康；缺口按月升序精确输出（跨年连续） | `PlayLogPartitionRulesTest` |
| `statusIsConsistent` / `detectsPmaxData` | 集成（需 MySQL） | 现网 `healthy` 与 `missing`/`pmaxHasData` 自洽；插 2030 行到 pmax → `pmaxHasData=true` 且不健康，删后恢复 | `PlayLogPartitionIntegrationTest` |
| `repairOnlySuperAdmin` / `repairIsIdempotent` | 集成（需 MySQL，会改表结构） | 运营 `GET` 200 / `POST` 403 `20007`；超管连调两次 `existing` 集合不变 | `PlayLogPartitionIntegrationTest` |
| `weights` / `negatives` / `dayZero` / `decay` / `todayLargerThanHeat` / `futurePublish` / `clamps` / `keys` | 单元 | 权重 1/3/5、负值按 0、当日加权、每 7 天摊薄一半、heat 小于当日分按 0、未来上线按 0、int 上界、Redis key 形状 | `HeatRulesTest` |
| `playOncePerSession` / `finishOncePerDay` | 集成（需 MySQL + Redis） | 同一会话续报只 +1；完播 +3 且同日不再加，第二场只 +1 | `HeatIntegrationTest` |
| `unlockOnce` / `flushIsIdempotent` | 集成（需 MySQL + Redis） | 解锁 +5 且重复解锁不加；落库把当日总分加到 heat、重复执行不重复累加、hot_score 按公式 | `HeatIntegrationTest` |
| `recomputeAllUsesFormula` / `recomputeSkipsOfflineDrama` | 集成（需 MySQL + Redis） | 全量重算按公式覆盖排序分；下线剧不参与 | `HeatIntegrationTest` |
| `deleteDraftDrama` / `deleteOfflineDrama` | 集成（需 MySQL） | 草稿与下线剧可删，分集/任务/进度/追剧一并清掉 | `ContentDeleteIntegrationTest` |
| `rejectOnlineDrama` / `rejectUnlockedDrama` | 集成（需 MySQL） | 上线剧 409 `60001`；有解锁记录 409 `60006`，数据一行没少 | `ContentDeleteIntegrationTest` |
| `operatorForbidden` / `episodeDelete` / `episodeRejects` | 集成（需 MySQL） | 运营删剧 403 `20007`；单集可删并回写总集数；上线剧的集与已解锁的集被拒 | `ContentDeleteIntegrationTest` |
| `episodeNoGapKept` | 集成（需 MySQL） | 删第 2 集后集号留洞 1、3，不重排 | `ContentDeleteIntegrationTest` |

| `canAddBelowLimit` / `cannotAddAtLimit` / `alreadyFavoritedIgnoresLimit` / `deletedFlag` / `limitMatchesDoc` | 单元 | 500 部上限边界、已在追不占额度、软删标记翻转 | `FavoriteRulesTest` |
| `toggleIsIdempotent` / `removeIsIdempotent` | 集成（需 MySQL） | 重复追剧/重复取消都不报错、不重复计数 | `FavoriteIntegrationTest` |
| `readdReusesRow` | 集成（需 MySQL） | 取消后再追是同一行复活，`created_at` 保留首次 | `FavoriteIntegrationTest` |
| `listOnlyOnline` / `detailCarriesFavorited` | 集成（需 MySQL） | 列表只出在线剧且 total 同口径；详情按登录态回带 `favorited` | `FavoriteIntegrationTest` |
| `addValidatesDrama` / `limitReached` / `anonymousRejected` / `dramaIdRequired` | 集成（需 MySQL） | 30001/30002、超限 20005、未登录 20001、缺参 10001 | `FavoriteIntegrationTest` |
| `dramaDetail_shouldMarkFavoritedFalseForAnonymous` | 集成（需 MySQL） | 匿名看详情追剧标记恒为 false | `ContentQueryIntegrationTest` |
| `withFavoritedReturnsNewInstance` / `withFavoritedKeepsOtherFields` / `withFavoritedCanUnmark` | 单元 | 追剧标记补写走新实例、其它字段不丢 | `DramaDetailRespTest` |

| `unlockBizId` / `normalizePrice` / `chargeable` | 单元 | 解锁幂等键格式、负价归零、免费与 0 价不算可扣 | `CoinRulesTest` |
| `registerGiftIsIdempotent` | 集成（需 MySQL） | 赠币只发一次、重复调用余额不叠加、流水仅一条 | `WalletIntegrationTest` |
| `unlockPaidEpisode` | 集成（需 MySQL） | 扣 30 后余额 30，再解锁 `cost=0`、记录与流水各一条 | `WalletIntegrationTest` |
| `freeEpisodeUnlock` | 集成（需 MySQL） | 免费集不扣币、不写解锁记录 | `WalletIntegrationTest` |
| `insufficientBalance` | 集成（需 MySQL） | 余额 10 解锁 30 → 40001，余额不变、无记录无流水 | `WalletIntegrationTest` |
| `concurrentUnlockChargesOnce` | 集成（需 MySQL） | 双线程抢同一集：只扣一次、记录流水各一条 | `WalletIntegrationTest` |
| `accessAfterUnlock` | 集成（需 MySQL） | 解锁后播放放行、未解锁集仍锁、匿名仍锁、详情页锁标同步 | `WalletIntegrationTest` |
| `accountAndFlows` | 集成（需 MySQL） | 余额/累计值正确，流水按时间倒序 | `WalletIntegrationTest` |
| `unlockValidatesTarget` / `anonymousRejected` | 集成（需 MySQL） | 30001/30003、未登录三接口 20001 | `WalletIntegrationTest` |

| `signIsStable` / `verify` / `orderNo` / `packages` | 单元 | 签名稳定且小写 hex、大小写与篡改校验、单号 22 位、三档套餐金币=金额 | `PaySignatureTest` |
| `packagesArePublic` / `createValidates` | 集成（需 MySQL） | 套餐公开可读且金币金额一致；下单未登录 401、套餐不存在 10001 | `OrderIntegrationTest` |
| `mockPayGrantsOnce` | 集成（需 MySQL） | Mock 支付后余额 600，重复支付不叠加、流水一条 | `OrderIntegrationTest` |
| `callbackRejectsBadInput` | 集成（需 MySQL） | 签名错 40005、金额不符 40004，都不发币 | `OrderIntegrationTest` |
| `callbackIsIdempotent` / `concurrentCallbackGrantsOnce` | 集成（需 MySQL） | 重复回调与并发回调都只发一次币 | `OrderIntegrationTest` |
| `orderIsolation` / `unsupportedChannel` / `accountReflectsRecharge` | 集成（需 MySQL） | 别人的单 40002、未开通渠道 40006、余额与流水对平 | `OrderIntegrationTest` |
| `createSetsExpireAt` / `payBeforeExpire` | 集成（需 MySQL） | 下单写 `expireAt = createdAt + 15min`（±5s）；未过期 Mock 支付正常发币 | `OrderExpireIntegrationTest` |
| `payAfterExpire` / `getClosesLazily` | 集成（需 MySQL） | 过期后 Mock 支付 40007 且单变已关闭；过期后查单惰性关单、仍返回 200 | `OrderExpireIntegrationTest` |
| `lateCallbackStillGrants` | 集成（需 MySQL） | 已关单的订单收到合法回调照常发币、订单回已支付，重复回调只发一次 | `OrderExpireIntegrationTest` |
| `closeJobBulk` / `nullExpireNeverClosed` | 集成（需 MySQL） | 定时任务只关过期单、重复跑为 0 行；`expire_at` 为空的历史单不误关 | `OrderExpireIntegrationTest` |
| `catchesAllTypes` | 集成（需 MySQL） | 四类差异都能抓到，expected/actual 正确 | `ReconcileIntegrationTest` |
| `rerunIsIdempotent` / `cleanUserHasNoDiff` | 集成（需 MySQL） | 重跑同一天差异不翻倍；账对平的用户不产生差异 | `ReconcileIntegrationTest` |
| `reconcileNeverWritesMoney` | 集成（需 MySQL） | 对账后余额与流水原样不动 | `ReconcileIntegrationTest` |

| `saltedAndVerifiable` / `rejectsWrongOrMalformed` / `rejectsBlank` | 单元 | 盐随机、校验通过、错密码与坏格式 false、空密码拒绝 | `PasswordHasherTest` |
| `loginSucceeds` / `loginRejectsWrongCredentials` | 集成（需 MySQL） | 登录返回令牌与角色、回填登录时间；密码错与账号不存在同文案 20006 | `AdminAuthIntegrationTest` |
| `disabledAdminIsBlocked` / `roleComesFromDatabase` | 集成（需 MySQL） | 停用后登录 403 且旧令牌失效；角色以库为准 | `AdminAuthIntegrationTest` |
| `meRequiresAdminToken` / `adminTokenCannotUseUserApi` | 集成（需 MySQL） | 后台/观众令牌互不通用；无令牌 401 | `AdminAuthIntegrationTest` |
| `bootstrapCreatesOnlyWhenEmpty` | 集成（需 MySQL） | 表为空时建超管，重复引导不重复建 | `AdminAuthIntegrationTest` |

| `publishAllowsDraftAndOffline` / `publishRejectsOnline` / `offlineOnlyFromOnline` | 单元 | 剧的三条合法流转与非法流转 | `DramaStatusMachineTest` |
| `episodeOfflineOnlyFromReady` / `episodeOnlineOnlyFromOffline` | 单元 | 单集上下架只认可播与已下架 | `DramaStatusMachineTest` |
| `createIsDraftAndListable` / `duplicateEpisodeNo` | 集成（需 MySQL） | 建剧默认草稿、后台列表可见；重复集号 409 60004 | `AdminContentIntegrationTest` |
| `publishRequiresPlayableEpisode` / `publishRequiresFreeEpisodeThenSucceeds` | 集成（需 MySQL） | 无可播 60002、无免费 60003；补齐后上架成功、总集数与发布时间正确 | `AdminContentIntegrationTest` |
| `offlineHidesFromFrontAndPlay` / `episodeOfflineAndOnline` | 集成（需 MySQL） | 整剧下架前台与播放 404；单集下架只影响该集 | `AdminContentIntegrationTest` |
| `audienceTokenRejected` / `auditLogWritten` | 集成（需 MySQL） | 观众令牌 401；每个写动作落一条审计 | `AdminContentIntegrationTest` |
| `uploadSourceCreatesTaskAndMarksReady` / `uploadCover` | 集成（需 MySQL + RustFS） | 直传后确认写 key、建任务、回写可播与时长；封面写 cover_key | `AdminMediaIntegrationTest` |
| `rejectForeignKey` / `rejectMissingObject` | 集成（需 MySQL + RustFS） | key 越界 10001；对象不存在 60005 | `AdminMediaIntegrationTest` |

| `usernameRules` / `passwordRules` / `roleAndStatusRules` | 单元 | 用户名 4–32 位、密码 8–64 位含字母数字、角色与状态只认约定值 | `AdminAccountRulesTest` |
| `protectionRules` / `activeSuperDetection` | 单元 | 不能停用自己、只剩一个启用超管不能降级、启用超管判定 | `AdminAccountRulesTest` |
| `operatorIsForbidden` | 集成（需 MySQL） | 运营调 5 个账号接口全 403 `20007` | `AdminAccountIntegrationTest` |
| `listAndCreate` / `createValidatesInput` | 集成（需 MySQL） | 建号后列表可见、响应无 `passwordHash`；大小写判重 61001、弱密码 61005、非法用户名 10001 | `AdminAccountIntegrationTest` |
| `selfProtection` / `lastSuperAdminProtected` | 集成（需 MySQL） | 停用自己 61002；只剩一个启用超管时降级（含自己）61003，建第二个后放行 | `AdminAccountIntegrationTest` |
| `resetPasswordTakesEffect` / `statusBlocksLogin` / `unknownAccount` | 集成（需 MySQL） | 重置后旧密码 401、新密码 200；停用后登录 403 `20004` 且旧令牌失效；不存在账号 61004 | `AdminAccountIntegrationTest` |
| `auditLogWritten` | 集成（需 MySQL） | 建号/停用/改角色/重置各一条中文审计，且不含密码 | `AdminAccountIntegrationTest` |
| 登录锁定规则 | 单元 | 用户名归一（大小写/空白/null）、失败键与锁键前缀、默认 5 次 15 分钟、锁定时长文案换算 | `AdminLoginRulesTest` |
| `lockAfterMaxFail` / `lockExpires` | 集成（需 MySQL + Redis） | 前 4 次 401、第 5 次 429 `61006`（文案含 15 分钟）；随后正确密码仍 429；删锁键后可登录 | `AdminLoginLockIntegrationTest` |
| `successResetsCounter` / `unknownUserAlsoLocked` | 集成 | 成功后失败键清零、可再承受 4 次错；不存在的用户名同样 5 次锁定，不泄露存在性 | `AdminLoginLockIntegrationTest` |
| `resetPasswordClearsLock` / `bannedNotCounted` | 集成 | 超管重置密码后锁键消失、新密码立即可登；停用账号 6 次 403 不计数 | `AdminLoginLockIntegrationTest` |
| 播放明细口径 | 单元 | 日期必填/颠倒/92 天边界、单日区间、导出 1 万行边界 | `PlayLogQueryRulesTest` |
| `filtersByDramaAndDate` / `filtersByUidAndFinished` | 集成（需 MySQL） | 剧 + 日期左闭右开、倒序；uid + 完播同时生效，手机号脱敏 | `AdminPlayLogQueryIntegrationTest` |
| `deletedUserStillListed` / `rejectsBadRanges` | 集成 | 已注销用户明细在、手机号空；缺日期/颠倒/93 天都 400 `10001` | `AdminPlayLogQueryIntegrationTest` |
| `exportCsv` / `exportRequiresRange` | 集成 | `text/csv` + 文件名 + BOM + 表头 + 行数、逗号剧名加引号；导出同样要求日期 | `AdminPlayLogQueryIntegrationTest` |

后台（`web-admin`，`npm test`）：

| 用例组 | 覆盖点 | 文件 |
| --- | --- | --- |
| 状态映射 | 剧/集状态文案与颜色、未知码兜底、可上架/可下架判定 | `status.test.ts` |
| 格式化与校验 | 毫秒转本地时间、空值显示 -、只收 mp4、超 500MB 拒绝、时长 mm:ss | `format.test.ts` |
| 上传三步 | 校验不过不发请求、取凭证→PUT→确认、PUT 失败不确认、只重试确认 | `useUploader.test.ts` |
| 登录态 | 未登录判定、登录写 token 并补 me、me 失败整体回滚、退出清内存与本地 | `adminAuth.test.ts` |
| 账号权限 | 只认超管、角色文案、自己不可停用、停用提示、用户名与密码预校验 | `adminRules.test.ts` |
| 播放明细筛日期 | 本地日期补零、近 7 天含今天、跨月、未来日期夹取、校验文案、参数拼装去空值、`mm:ss` | `playLogQuery.test.ts` |
| 手机号加解密 | 加解密往返、随机 IV（同号密文不同）、摘要稳定 64 位、篡改必失败、占位与未知版本拒绝、明文判定 | `PhoneCryptoTest` |
| 加密写入与检索 | 注册后库里只有摘要与密文、`/me` 仍脱敏；同号复用账号；注销后两列 NULL 且原号可再注册；后台批量取号已注销不返回 | `PhoneEncryptionIntegrationTest` |

前端（`web-h5`，`npm test`）：

| 用例组 | 覆盖点 | 文件 |
| --- | --- | --- |
| 节流与取整 | 10 秒内只报一次、flush 无视节流、无时长不发、向下取整并夹到 0、reset 后新集立刻可报、发送失败不冒泡 | `useProgressReporter.test.ts` |
| 续播规则 | 只有入口集用 resumeAt、非入口集不消耗 pending、显式起点优先 | `useProgressReporter.test.ts` |
| 播放器实例 | 挂媒与 seek、切集后旧实例迟到回调被挡、403 走重签、致命错误才提示、destroy 清状态、原生 HLS 兜底、不支持时给错误 | `useEpisodePlayer.test.ts` |
| 登录态 | 登录/退出写清 localStorage、401 刷新一次后重放、并发 401 只刷新一次、刷新失败清空、非 401 不刷新、无 refresh 不刷新、重放仍 401 不死循环 | `auth.test.ts` |
| 追剧按钮 | 乐观翻转、取消、以后端返回为准、失败回滚并透传后端文案、无 message 兜底、未登录只跳登录、连点只发一次、请求中 sync 不覆盖、clearHint | `useFavoriteToggle.test.ts` |
| 解锁弹层 | 先确认再请求、成功刷新余额、alreadyUnlocked 当成功、40001 单独标记、其它错误透传文案、401 跳登录、连点只发一次、取消与请求中取消 | `useUnlock.test.ts` |
| 充值弹层 | 打开拉套餐且只拉一次、默认选第一档、拉套餐失败留弹层、切档同步金额、下单后支付并回调一次、Mock 关闭如实提示、下单失败透传、连点只走一次、支付中不许关、401 跳登录 | `useRecharge.test.ts` |
| 协议同意 | 默认未同意、同意后写版本号且重建仍生效、旧版本要求重新同意、撤回清空、存储不可用按未同意且不抛错 | `stores/legal.test.ts` |
| 同意弹窗 | 未同意显示遮罩与两个协议入口、同意后消失并落本地、点不同意切说明态不关闭、协议页时收起、回首页再盖上 | `LegalGate.test.ts` |
| 登录勾选 | 未勾选不发请求并提示、勾选后正常提交、勾选框默认不选中 | `LoginView.test.ts` |
| 注销账号 | 未勾选不发码、发码自动填码、验证码不足不可提交、成功后只回调一次并关弹层、失败保留文案、提交中不可重复提交、提交中不可取消、重开清空状态 | `useDeleteAccount.test.ts` |

## 执行结果

```
默认：    Tests run: 319, Failures: 0, Errors: 0, Skipped: 192
对象存储：Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.storage=true）
转码链路：Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.transcode=true）
任务抢占：Tests run: 4,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true）
Worker：  Tests run: 1,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.worker=true）
播放链路：Tests run: 3,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.play=true）
内容查询：Tests run: 7,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest=ContentQueryIntegrationTest）
验证码：  Tests run: 5,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.redis=true -Dtest=SmsCodeServiceIntegrationTest）
登录链路：Tests run: 7,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.auth=true -Dtest=AuthFlowIntegrationTest）
播放鉴权：Tests run: 6,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.play=true -Dtest=PlayGatewayIntegrationTest）
播放进度：Tests run: 7,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest=PlaybackIntegrationTest）
追剧收藏：Tests run: 14, Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest='FavoriteRulesTest,FavoriteIntegrationTest'）
金币解锁：Tests run: 12, Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest='CoinRulesTest,WalletIntegrationTest'）
充值订单：Tests run: 13, Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest='PaySignatureTest,OrderIntegrationTest'）
三方对账：Tests run: 4,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest=ReconcileIntegrationTest）
注销账号：Tests run: 6,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dyc.it.redis=true -Dtest=UserDeletionIntegrationTest）
登录锁定：Tests run: 6,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dyc.it.redis=true -Dtest=AdminLoginLockIntegrationTest）
播放明细：Tests run: 6,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest=AdminPlayLogQueryIntegrationTest）
手机号加密：Tests run: 4,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dyc.it.redis=true -Dtest=PhoneEncryptionIntegrationTest）
分区健康：Tests run: 4,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest=PlayLogPartitionIntegrationTest）
运营查询：Tests run: 7,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.db=true -Dtest=AdminInsightIntegrationTest）
七组同跑：Tests run: 319, Failures: 0, Errors: 0, Skipped: 0   （storage+transcode+db+worker+play+redis+auth 门控齐开）
前端单测：Tests 87 passed (87)                              （cd web-h5 && npm test）
前端构建：vue-tsc --noEmit 通过，vite build 通过
后台单测：Tests 73 passed (73)                              （cd web-admin && npm test）
后台构建：vue-tsc --noEmit 通过，vite build 通过
接口冒烟：34 项全过                                         （./scripts/smoke.sh）
```

集成用例靠 `@EnabledIfSystemProperty` 门控，本地默认跳过；CI 与 `./scripts/check.sh --full` 会全开，403 条一起跑。

**注意**：`ContentQueryIntegrationTest` 断言的是全表总数，会清空 `category`/`drama`/`episode`。手工演示数据用一条命令重灌（元数据 + 样片转码，跑完剧集才可播）：

```
./scripts/seed_all.sh
```

## 手工验收记录（P3-01 播放进度，2026-12-10）

接口实测（本地 8080，演示剧 9301）：

| 项 | 结果 |
| --- | --- |
| 上报 42s/120s | `positionSec=42, finished=false` |
| 再报更小值 10s | 仍为 42，库里没改小 |
| 播放信息 `resumeAt` | 42；匿名访问为 0 |
| 观看历史 | 1 条，剧名/集号/42s/35%/未完成，按最近观看排序 |
| 付费未解锁集上报 | 403 + 30005 |
| 完播后再报 30s | 位置保持 120、`finished=true`、`resumeAt` 归 0 |

## 已知未覆盖项

| 项 | 原因 | 计划 |
| --- | --- | --- |
| Flyway 迁移脚本正确性 | 手工验证（V1~V3 均已建出） | 需要时改用 Testcontainers 做「空库全量迁移」 |
| ffmpeg 进程超时/强杀分支 | 需构造卡死进程，成本高 | 视故障复盘决定 |
| 真实 OSS/COS | 只有本地 RustFS | 上线前用预发桶跑一遍 |
| 全局异常兜底分支（未知异常） | 需构造触发 500 的场景 | P1 |
| 前端 e2e | 目前靠手工在浏览器点一遍 | P2 引入 Playwright，覆盖起播与切档 |
| 切片 Range 请求 | 单片 < 2MB，暂不需要 | 出现拖动卡顿时补 |
| 大文件分片上传 | 本步只做单次 PUT | P6 前按需要补 |

## 手工验收记录（P0）

| 项 | 结果 |
| --- | --- |
| `docker compose up -d` 三件套健康 | 通过（yc-mysql / yc-redis / yc-rustfs 均 healthy） |
| Flyway 自动建表 | 通过（`app_user` + `flyway_schema_history`） |
| `GET /api/v1/system/info` | 200，返回版本 0.1.0 与 traceId |
| `GET /actuator/health` | `{"status":"UP"}` |
| RustFS S3 端口 | 匿名请求返回标准 S3 `AccessDenied`，协议正常 |
## 手工验收记录（P0~P2-02 全链路，2026-12-10）

启动前置：`cd deploy && docker compose up -d`、后端 `local` profile、H5 `npm run dev`。

| 项 | 结果 |
| --- | --- |
| 全量测试（storage/transcode/db/worker/play/redis/auth 七个门控全开） | 82 跑 0 跳过，全绿 |
| `GET /api/v1/system/info` | 200，version 0.1.0，profile local，带 traceId |
| `GET /api/v1/content/categories` | 200，三条分类按 sort 升序 |
| `GET /api/v1/content/dramas?sort=hot` | 200，只出上线剧，hot_score 降序，total 正确 |
| `GET /api/v1/content/dramas/9301` | 200，分集只含 status=1（草稿集被过滤） |
| `GET /api/v1/content/dramas/9303`（草稿剧） | 404 + 30001，与不存在同码 |
| `GET /api/v1/play/9301/episodes/1` | 200，返回 masterUrl/token/profiles=[360p] |
| master → index → seg_000.ts 三跳 | 全部 200，Content-Type 分别 mpegurl / mpegurl / mp2t，切片 255 KB |
| 伪造 token 拉 master | 403 + 50003 |
| 未转码的 `9302/1` | 409 + 50001 |
| 发码 | 200，expireIn=300，local 回传 debugCode |
| 60 秒内重复发码 | 429 + 10002 |
| 错码登录 | 400 + 20003 |
| 正确码登录 | 200，自动注册昵称「用户6666」，手机号脱敏 139****6666 |
| `/api/v1/user/me` 带 token / 不带 token / 带 refresh | 200 / 401+20001 / 401 |
| refresh 轮换 | 200 换新对；旧 refresh 再用 → 401 + 20002 |
| 已消费的验证码复用 | 400 + 20003（提示已失效） |
| 手机号格式非法 | 400 + 10001 |
| 浏览器实际播放（`localhost:5173/play/9301/1`） | 视频自动起播、进度条前进、360p 档可选，控制台无 warn/error |

已知观察：H5 首页仍是 P0 的探活页（只有版本号与播放联调入口），内容接口尚未接到页面上——前端消费内容 API 属于 P2-03 之后的前端联调。

## 手工验收记录（P2-04 H5 前端，2026-12-10）

| 项 | 结果 |
| --- | --- |
| 首页分类与列表 | 3 分类 / 2 部上线剧，草稿剧不出现；切分类、切排序、空态、总数都正确 |
| 详情页选集 | 只出可播集；免费集显示「免费」，付费集显示「🔒 30」 |
| 免费集播放 | hls.js 起播、360p 档位可选、上一集禁用、下一集可点 |
| 付费集未登录 | 播放页显示「登录后可观看本集」，播放器不加载；点去登录带 `redirect` |
| 登录页 | 取码按钮 60 秒倒计时；local 回传 debugCode 自动填入并提示 |
| 付费集已登录未解锁 | 显示「本集需 30 金币解锁」，无 video 元素、无播放请求 |
| 登录态 | 刷新保持，退出即清；令牌存 localStorage（key 前缀 `yc.`） |
| 构建 | `npm run build` 通过，hls.js 为懒加载 chunk（600 kB，仅播放页加载） |

前端暂无自动化测试；Playwright 端到端在 P5 前引入（见「已知未覆盖项」）。本轮浏览器实测覆盖上述 8 项。

## 手工验收记录（P4-01 单窗口连播播放器，2026-12-11）

前端仍无自动化，本步手工覆盖 12 项，明细见 `docs/design/P4-01-单窗口连播播放器.md` 的「验收记录」。

要点：单 `<video>` 单 hls、切集原地换流不重挂组件、自动连播可关、末集不循环、`resumeAt` 只对入口集生效、倍速与连播开关落 `localStorage`、URL 始终等于当前集。

未覆盖：末集「全剧终」卡片（演示数据缺少第 2 集可播媒体）、真机 touch 手势（桌面环境用键盘 ↑↓ 与单击验证同一指令链）。

## 手工验收记录（P4-02 充值下单与支付回调，2026-12-11）

接口实测（本地 8080，新号 13900005001，未转码样片不影响本链路）：

| 项 | 结果 |
| --- | --- |
| `GET /api/v1/orders/packages` | 200，三档 600/1800/3000，金币与金额一致 |
| 新号余额 | 60（新人赠币） |
| `POST /api/v1/orders` packageId=2 | 200，`orderNo=YC…`（22 位）、`amountCents=1800`、`status=0`、`mockPay=true` |
| `POST /orders/{no}/mock-pay` | 200，`status=1`、`paidAt` 有值；余额 1860 |
| 再次 `mock-pay` | 200，`status=1`，余额仍 1860（不重复发币） |
| 流水 | 「充值 1800 金币 +1800 / 余额 1860」「新人见面礼 +60」倒序两条 |
| 回调错签名 | 403 + `40005` |
| 回调金额 500 ≠ 600 | 400 + `40004`，不发币 |
| 回调正确签名（`orderNo|channelNo|amountCents`） | 200，`status=1`，余额 2460 |
| 重复回调同一流水 | 200，余额仍 2460，只发一次 |

迁移踩坑记录：`V7__create_recharge_order.sql` 文件尾部曾被写入 shell 收尾行（`__agent_infra_status=$?` 等），Flyway 在空库执行时报 `1064` 并**把失败记录写进 `flyway_schema_history`**；后续每次启动都因「Detected failed migration to version 7」直接失败。修复方式：删掉脚本里的杂行后 `DELETE FROM flyway_schema_history WHERE version='7'`（必要时先 `DROP TABLE recharge_order`）再重启。教训：迁移脚本写入后要看一眼文件尾部，Flyway 失败后必须先清历史行再重跑。

## 手工验收记录（P4-04 对账，2026-12-11）

| 项 | 结果 |
| --- | --- |
| `POST /system/reconcile/run?date=2026-12-11` 不带密钥 | 403 + `40005` 补跑密钥错误 |
| 同接口带 `X-Yc-Admin-Key` | 200，`orders=3 / flows=3 / accounts=13 / diffs=0` |
| 再跑一次 | 200，数值不变；`reconcile_run` 仍一条 |
| 库内账户余额 vs 流水加总 | 无不一致行 |
| `reconcile_diff` / `reconcile_run` | 结构按 V8 建出，无差异时 diff 为空 |

踩坑：新集成测试漏了 `@ActiveProfiles("local")`，会走 `application.yml` 默认端口 3306，报 `Connection refused`；DB 门控的测试类必须带 `local` profile。

## 手工验收记录（P5-03 运营后台页面，2026-12-11）

浏览器实测（`web-admin` 5174，登录 `admin` / `yc-admin-dev-2026`，后端 8080 + 演示数据）：

| 项 | 结果 |
| --- | --- |
| 未登录访问 `/dramas` | 被守卫挡回 `/login` |
| 登录 | 成功跳 `/dramas`，右上角显示「易宸超管 / 超管」 |
| 列表三行 | 集数显示 `0/1`、`1/2`、`2/4`，与聚合接口一致；草稿剧封面位显示剧名首字 |
| 草稿剧「上架」 | 置灰，悬停提示「还没有可播的分集，先上传并等转码完成」 |
| 封面直传 | 选 9301.jpg → 进度 0% → 100% → 缩略图回显，列表页封面同步出现（证明 RustFS CORS 放行 5174） |
| 新建分集 | 集号默认 4（自动取最大集号 +1）；建出第 4 集后状态「待转码」、时长 `-` |
| 编辑第 2 集 | 标题与 30 金币预填，不显示集号（建好后不可改） |
| 下架整剧 | 二次确认 → 状态变「下线」、按钮换「上架」 |
| 再上架 | 二次确认 → 状态回「上线」、前台恢复可播 |
| 新建剧 | 建完跳详情页，顶部「草稿」、上架置灰、分集区提示「还没有分集，先新建一集」 |
| 订单与流水 / 数据看板 | 占位页正常，菜单高亮跟随路由 |

验收后已用 `scripts/seed_demo.sql` 重灌演示数据，测试期产生的第 4 集与回归剧已清除。

## 手工验收记录（P5-04 后台账号管理，2026-12-11）

浏览器实测（`web-admin` 5174，超管 `admin`，先建联调号 `operator01`）：

| 项 | 结果 |
| --- | --- |
| 超管侧栏 | 出现「账号管理」，自己那行带「我」标签，停用按钮置灰 |
| 新建运营账号 | `operator01` 创建成功，列表按 id 倒序，最近登录 `-` |
| 运营视角 | 登录后菜单没有「账号管理」；手敲 `/admins` 被守卫带回 `/dramas` |
| 自己降级 | 弹确认 → 后端 409「至少保留一个启用中的超管」→ 下拉回滚 |
| 停用他人 | 二次确认 → 状态「停用」；该账号登录 403 `20004` |
| 启用 | 恢复「正常」，可正常登录 |
| 重置密码 | 旧密码 `oper-2026` 401、新密码 `oper-new-2026` 200 |
| 审计 | `ADMIN_CREATE / ADMIN_STATUS（停用、启用）/ ADMIN_RESET_PASSWORD` 四条中文记录，无密码 |

联调号与它的审计记录已在验收后删除。

## 手工验收记录（P5-05 订单与流水页，2026-12-11）

浏览器实测（`web-admin` 5174，超管 `admin`，库里 9 笔 smoke 订单、57 条流水、1 个对账批次）：

| 项 | 结果 |
| --- | --- |
| 充值订单页签 | 9 条倒序，订单号/脱敏手机（`139****6312（9802041）`）/金币 1800/`¥18.00`/MOCK/已支付/下单与支付时间齐全 |
| 按 uid 搜索 | 输 `9802008` → 共 2 条，正好是这个用户的两笔（¥6.00 与 ¥18.00） |
| 金币流水页签 | 57 条，同一用户可见「充值 +1800 → 解锁 -30 → 注册赠币 +60」时间倒序；正数绿、负数红 |
| 对账差异页签 | 顶部批次「2026-12-11 · 订单 9 / 流水 9 / 账户 40 · 差异 0」；默认业务日昨天 → 空态「这一天没有对账差异」 |
| 人为造差异 | 把 `coin_account.balance` 改少 30 后补跑对账 → 页面切到当天出现 1 条「账户余额与流水合计不一致 / 应有 1830 / 实际 1800 / 待处理」，手机号脱敏 |
| 恢复 | 余额改回、删差异行、重跑对账 → 批次差异数回 0、页面空态；库里无残留 |
| 只读约束 | 三页没有任何修改按钮；差异页固定提示「需人工核对后走补偿，本页不支持直接改账」 |
| 运营可见 | 四个接口只要后台令牌（运营令牌 200），未登录 401 |

## 手工验收记录（P5-06 数据看板，2026-12-11）

浏览器实测（`web-admin` 5174，超管 `admin`，库里 9 笔已支付订单、57 条流水）：

| 项 | 结果 |
| --- | --- |
| KPI 卡 | 今日充值 `¥150.00`（9 笔已支付）、解锁 8、新增 15、播放集数 9（完播 2）、完播率 `22.2%`（2/9）、近 7 天充值 `¥150.00` |
| 与订单页对数 | 今日充值合计与「订单与流水 → 已支付」筛选合计一致；解锁数与流水页解锁条数一致 |
| 趋势图 | 近 7 天 7 个点、近 30 天 30 个点，无数据日补 0 贴底；30 天轴标签抽稀为 `11-12/11-17/11-22/11-27/12-02/12-07/今天`，不再互相压字 |
| 区间切换 | 点「近 30 天」后选中态正确（`checked` 落在该项），第 6 张卡文案与热剧榜标题同步变「近 30 天」 |
| 布局 | 切换器不换行；热剧榜表格不再横向溢出 |
| 热剧榜 | 第 1 名「隐婚总裁请签字」播放 11 / 完播 4 / 解锁 8，与库内 `play_record`、`unlock_record` 复算一致 |
| 权限 | 未登录 401；运营令牌 200 |

已知现象：`el-radio-button` 点选后会留一圈 Element Plus 默认 focus 外框，不影响选中态，不处理。

## 用例统计（P5-06 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 208 跑 / 115 跳过 |
| 后端七组门控齐开 | 208 跑 / 0 跳过 |
| H5（vitest） | 57 |
| 后台（vitest） | 48 |
| 接口冒烟 | 34 |

## 手工验收记录（P3-06 剧集搜索，2026-12-11）

浏览器实测（H5 5173，演示数据 3 部剧）：

| 项 | 结果 |
| --- | --- |
| 首页入口 | 品牌行下胶囊搜索条，点击进 `/search`，输入框自动聚焦 |
| 搜「隐婚」 | 找到 1 部「隐婚总裁请签字」，带集数与热度，点进详情正常 |
| 搜「重生」 | 找到 1 部「重生之我在都市当大佬」 |
| 搜副标题 | 搜「一夜暴富」同样命中 9302（副标题参与匹配） |
| 草稿剧 | 搜「未上线」→ 空态「没有找到「未上线」」，9303 不露出 |
| 搜「%」 | 空态，不返回全表（通配符已转义） |
| 空态按钮 | 点「看看大家都在看」回到热门列表 |
| 清空 | 点 × → URL 回 `/search`、热门补回；不再出现「找到 0 部」 |
| 返回保留 | 结果进详情再返回：关键词与结果原地恢复 |
| 免登录 | 全程未登录可搜 |

## 用例统计（P3-06 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 219 跑 / 126 跳过 |
| 后端七组门控齐开 | 219 跑 / 0 跳过 |
| H5（vitest） | 67 |
| 后台（vitest） | 48 |
| 接口冒烟 | 34 |

## 手工验收记录（P5-07 操作日志查询页，2026-12-11）

浏览器实测（`web-admin` 5174，库里 13 条真实历史日志）：

| 项 | 结果 |
| --- | --- |
| 超管菜单 | 出现「操作日志」，点进去列表按时间倒序 |
| 动作标签 | 新建剧 / 上架剧 / 下架剧 / 新建分集 / 更换封面 / 上传源片 全部中文 |
| JSON 可读化 | `{"from":2,"to":1,"episodes":4}` 渲染成「原状态：下线、新状态：上线、集数：4」；分集状态按分集语义翻译 |
| 动作筛选 | 选「上架剧」→ 3 条 |
| 关键词 | 输「隐婚」→ 1 条「更换封面」，说明里带剧名 |
| 抽屉 | 点行打开：时间、操作人（名称+ID）、动作（中文+原始串）、对象（类型+ID）、IP、说明逐项显示 |
| 运营视角 | 登录后菜单只剩剧集管理 / 订单与流水 / 数据看板；手敲 `/audit-logs` 被带回 `/dramas` |
| 接口闸门 | 运营令牌请求 → 403 `20007`；未登录 → 401 |
| 清理 | 联调运营号 `opaudit01` 与其创建日志已删 |

## 用例统计（P5-07 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 228 跑 / 135 跳过 |
| 后端七组门控齐开 | 228 跑 / 0 跳过 |
| H5（vitest） | 67 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P4-05 订单超时关单，2026-12-11）

接口实测（后端 local，Mock 渠道）：

| 项 | 结果 |
| --- | --- |
| 下单 | 回带 `expireAt`，`expireAt - createdAt` = 15.0 分钟 |
| 过期后 mock-pay | 400 `40007`「订单已超时关闭，请重新下单」，单变 `status=2`，余额不变 |
| 过期后查单 | 200，`status=2`（惰性关单生效） |
| 定时任务 | 手动把截止时间改到过去，下一分钟整点日志 `closed 1 expired recharge orders`，单变 `status=2` |
| 关单后迟到回调 | 第一次回调 200 且 `status` 回 1，余额 +1800；第二次回调仍只发一次，日志 warn `closed by timeout but channel paid it` |
| 未过期支付 | 照常发币，`status=1` |
| 清理 | 实测账号与其订单/流水/账户已删 |

## 用例统计（P4-05 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 235 跑 / 142 跳过 |
| 后端七组门控齐开 | 235 跑 / 0 跳过 |
| H5（vitest） | 67 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P3-07 播放明细与分区，2026-12-11）

接口 + 库实测（后端 local，真实播放上报）：

| 项 | 结果 |
| --- | --- |
| 首次上报 | `play_log` 出现 1 行，`started_at = last_at`，Redis `yc:v1:play:sess:{uid}:{episodeId}` TTL 1787 秒 |
| 连续上报 | 20s → 60s → 115s 合并同一行，`max_position_sec` 走到 115、`finished=1` |
| 完播后再看 | 会话键已删，新开第 2 行，`max_position_sec=10`、`finished=0`（不继承上一场的完播状态） |
| 未解锁集 | 报第 2 集（30 金币）被拒 `30005`，明细不落行 |
| 分区落位 | 当月行落在 `p202612`，`p202701` 起为 0 |
| 看板口径 | `summary` 返回 `plays=2 finishes=1 episodes=1 finishRate=0.5`，独立 SQL 复算一致 |
| 后台页面 | 副标题改为「播放次数按播放会话计…」；KPI 卡「今日播放集数 1 / 2 次播放 · 完播 1 次」；热剧榜 5 列（播放次数 2、播放集数 1、完播次数 1、解锁 9） |
| 清理 | 实测用 `13900006666` 与其 2 条明细保留，作为看板演示数据 |

## 用例统计（P3-07 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 255 跑 / 151 跳过 |
| 后端七组门控齐开 | 255 跑 / 0 跳过 |
| H5（vitest） | 67 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P3-08 热度计数，2026-12-11）

接口 + Redis + 库实测（后端 local，真实播放上报与解锁）：

| 项 | 结果 |
| --- | --- |
| 播放计分 | ep1 上报 10s / 30s / 60s 三次 → ZSET `yc:v1:heat:drama:daily:20261211` 中 9301 = 1（同一会话续报不加） |
| 完播计分 | 报到 115s（120s 的 95.8%，达 90% 线）→ 总 4；再报 118s（完播后已是新会话）→ 总 5，第二场只加播放分，去重键 `yc:v1:heat:finish:20261211:9812043:2188` 生效 |
| 解锁计分 | 解锁 9301 第 2 集（30 金币）→ +5 = 10；重复解锁返回 `alreadyUnlocked=true`、`cost=0`，分数不变 |
| 增量落库 | 19:30 批次日志 `heat flushed dramas=1 (yesterday=0, today=1)`，`heat` 1200 → 1205、`hot_score` 494 → 509 |
| 二次落库 | 19:35 批次把解锁的 5 分刷进：`heat` 1210、`hot_score` 524；19:40 批次无新增，`heat` 仍 1210（`flushed` ZSET = 10，求差为 0） |
| 公式核对 | heat 1210、当日 10、上线第 10 天 → (1210−10)/(1+10/7) = 494，再加 10×3 = 524，与库中一致 |
| 列表排序 | `GET /api/v1/content/dramas?sort=hot` 首位仍是 9301，`heat=1205`（当时批次尚未刷第二次） |
| 前端 | 零改动，排序本来就走 `hot_score` |

实测用 `13900008888` 播放 9301 ep1 并解锁 ep2，给 9301 实际加了 10 分；`./scripts/check.sh --full` 会重灌演示数据把 `heat` 重置回 1200，两条路径都不影响演示。

## 用例统计（P3-08 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 270 跑 / 157 跳过 |
| 后端七组门控齐开 | 270 跑 / 0 跳过 |
| H5（vitest） | 67 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P5-08 剧与集的删除，2026-12-11）

接口 + 库实测（后端 local，后台超管令牌）：

| 项 | 结果 |
| --- | --- |
| 删草稿剧（9903） | 200；日志 `content deleted, prefix=drama/9903/, objects=0`；`drama`/`episode`/`transcode_task`/`play_record` 查不到 |
| 删上线剧（9301） | 409 `60001`「上线中的剧不能删除，请先下架」，数据不变 |
| 删「下线 + 已解锁」剧 | 409 `60006`「该剧已有用户解锁记录，只能下架，不能删除」 |
| 删单集（nos `[1,2]`） | 200；剩余集号 `[1]`，`total_episodes` 2→1，无重排 |
| 删集后删剧 | 200；`episode`/`transcode_task` 按 `drama_id` 清零，`unlock_record` 仍在 |

页面实测（`localhost:5174`，`admin` 超管登录）：

| 项 | 结果 |
| --- | --- |
| 剧列表按钮 | 草稿两行「编辑 / 上架(禁用) / 删除」；上线两行只有「编辑 / 下架」，无删除 |
| 删剧确认框 | 「删除会一并清掉分集、转码任务、观看进度与存储文件，不可恢复。已有用户解锁过的剧会被拒绝（只能下架）。确定删除《…》？」 |
| 删剧结果 | 列表 4→3 条，toast「已删除」 |
| 分集表按钮 | 草稿剧每集「编辑 / 上传源片 / 删除」；确认框带集号与不可恢复说明 |
| 删集结果 | 分集 2→1，标题变「分集（0 / 1 可播）」，toast「已删除」 |

回归：`./scripts/check.sh --full` 全绿，`./scripts/smoke.sh` 34 项通过；实测产生的临时剧（9903/9905/9906/9907/9908）已删净，演示数据 9301/9302/9303 恢回种子状态。

## 用例统计（P5-08 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 279 跑 / 166 跳过 |
| 后端七组门控齐开 | 279 跑 / 0 跳过 |
| H5（vitest） | 67 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P6-01 协议与同意，2026-12-11）

浏览器实测（H5 5173，清空 `localStorage` 后首次打开）：

| 项 | 结果 |
| --- | --- |
| 首启弹窗 | 首页加载即出现全屏层「欢迎使用易宸短剧」，列出手机号 / 观看记录 / 金币订单 / 设备信息四项，两个协议为可点链接，默认未同意 |
| 看协议正文 | 点《隐私政策》跳 `/policy/privacy`，弹窗自动收起，八章正文可读（顶部「演示文本」黄条）；返回首页弹窗重新盖上 |
| 不同意 | 点「不同意」层内切到「不同意将无法使用」说明态，给「再看一遍协议」与「同意并继续」，`localStorage` 无记录 |
| 同意 | 点「同意并继续」后弹窗消失，首页正常；`localStorage.yc.legal.accepted = 2026-12-11`；刷新页面不再出现 |
| 登录页勾选 | 默认不勾；未勾点「登录 / 注册」不发请求，勾选框标红并提示「请先勾选「我已阅读并同意」后再登录」；勾选后登录成功跳 `/me` |
| 我的页入口 | 底部「关于易宸 · 用户协议 · 隐私政策」三个入口 + 版本号 `v1.6.0 内测版`（取自仓库根目录 VERSION） |
| 关于页 | 版本、运营主体、两个协议入口、客服邮箱（可复制）、内容举报（3 个工作日）、未成年人保护与注销指引 |
| 播放页提示 | 右上 10px 灰字「未成年人请在监护人指导下观看」，常驻不遮挡控件 |
| 旧版本失效 | 手写 `yc.legal.accepted = 2020-01-01` 后刷新，弹窗重新出现 |

回归：`./scripts/check.sh --full` 全绿（H5 单测 79），`./scripts/smoke.sh` 34 项通过。

## 用例统计（P6-01 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 279 跑 / 166 跳过 |
| 后端七组门控齐开 | 279 跑 / 0 跳过 |
| H5（vitest） | 79 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P6-02 自助注销账号，2026-12-11）

浏览器实测（H5 5173，测试号 `13900005555`，uid=28，登录赠币 60）：

| 项 | 结果 |
| --- | --- |
| 入口 | 「关于」页底部危险区「注销账号」按钮 + 「注销后账号无法恢复，请谨慎操作」，与协议链接分开 |
| 弹层 | 底部弹层：5 条后果（删进度/追剧、金币作废、凭证保留、手机号释放、不可恢复）+ 勾选行 + 验证码行 + 「再想想」/「确认注销」；未勾选时「确认注销」为禁用灰态 |
| 未勾选发码 | 不发请求，就地红色提示「请先勾选「我已了解上述后果」」 |
| 频控 | 登录发码后 60 秒内点「获取验证码」→「操作太频繁，请稍后再试」；满 60 秒后成功 |
| 发码成功 | 验证码自动填入 `651379`，提示「本地联调：验证码已自动填入」，「确认注销」转为可点 |
| 确认注销 | 弹层关闭，页面变「账号已注销 / 感谢使用易宸短剧，数据已按隐私政策处理 + 返回首页」；首页右上角回到「登录」 |
| DB 核对 | `app_user#28`：`phone=del:28`、`nickname=已注销用户`、`avatar_key=NULL`、`status=3`、`deleted=1`、`deleted_at=2026-12-11 20:34:19`；`coin_account.balance=0`；流水 `REGISTER_GIFT +60` → `WRITE_OFF -60「账号注销清零」`；`play_record` 剩 0 条 |
| 手机号释放 | 同号重新登录得新 uid=9812106、昵称「用户5555」、赠币 60；旧行 `del:28` 仍在、`deleted=1` |

回归：`./scripts/check.sh --full` 全绿（后端 285 跑 / 172 跳过，门控 285 跑 / 0 跳过，H5 87，后台 66），`./scripts/smoke.sh` 34 项通过。

## 用例统计（P6-02 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 285 跑 / 172 跳过 |
| 后端七组门控齐开 | 285 跑 / 0 跳过 |
| H5（vitest） | 87 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P6-03 后台登录失败锁定，2026-12-12）

接口实测（后端 8080，账号 `admin`）：

| 步骤 | 结果 |
| --- | --- |
| 连错 4 次 | 每次 401 `20006`「账号或密码不正确」 |
| 第 5 次 | 429 `61006`「登录失败次数过多，请 15 分钟后再试」 |
| 第 6 次用正确密码 | 仍 429 `61006`，不放行 |
| 删 `yc:v1:admin:login:fail:admin` 与 `...:lock:admin`（模拟到期/超管重置） | 正确密码 200，返回 `SUPER_ADMIN` 令牌 |

浏览器实测（后台 5174 `/login`）：

| 项 | 结果 |
| --- | --- |
| 锁定态输入正确密码点「登录」 | 停在登录页，表单下红字「登录失败次数过多，请 15 分钟后再试」，无令牌下发 |
| 清键后再点「登录」 | 跳 `/dramas`，toast「登录成功」，顶栏「易宸超管 / 超管」 |

回归：`./scripts/check.sh --full` 全绿（后端 295 跑 / 178 跳过，门控 295 跑 / 0 跳过，H5 87，后台 66），`./scripts/smoke.sh` 34 项通过。

## 用例统计（P6-03 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 295 跑 / 178 跳过 |
| 后端七组门控齐开 | 295 跑 / 0 跳过 |
| H5（vitest） | 87 |
| 后台（vitest） | 66 |
| 接口冒烟 | 34 |

## 手工验收记录（P6-04 播放明细查询与导出，2026-12-12）

浏览器实测（后台 5174 `/play-logs`，超管登录）：

| 项 | 结果 |
| --- | --- |
| 菜单与路由 | 侧栏「数据看板」下新增「播放明细」，点开 `/play-logs`；超管与运营都可见 |
| 默认查询 | 日期自动填近 7 天（2026-12-06 ~ 2026-12-12），表格 13 条倒序，底部「共 13 条」 |
| 行内容 | 剧名 + 「第 N 集」、`139****7777（9812084）`、`00:02 / 00:04`、完播行绿色「完播」标签；已注销用户显示 `#9812043（已注销）` |
| 按用户过滤 | 用户 ID 填 `9812043` → 查询 → 「共 2 条」，只剩该用户的两条会话 |
| 导出 CSV | 点「导出 CSV」→ toast「已导出 play-logs-2026-12-06_2026-12-12.csv」；`~/Downloads` 下文件首行为表头，含 BOM，13 行数据，手机号脱敏、完播为「是/否」 |

接口实测（后端 8080）：缺日期 400 `10001`「请选择日期范围」；`dateFrom=2026-09-01` 跨度超限 400 且文案含「92」；导出响应头 `Content-Type: text/csv;charset=UTF-8`、`Content-Disposition: attachment; filename="play-logs-...csv"`。

回归：`./scripts/check.sh --full` 全绿（后端 304 跑 / 184 跳过，门控 304 跑 / 0 跳过，H5 87，后台 73），`./scripts/smoke.sh` 34 项通过。

## 用例统计（P6-04 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 304 跑 / 184 跳过 |
| 后端七组门控齐开 | 304 跑 / 0 跳过 |
| H5（vitest） | 87 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |

## 手工验收记录（P6-05 手机号加密存储，2026-12-12）

接口与数据库实测（后端 8080，local，`backfill-enabled=true`）。本次前端零改动，所以没有页面步骤。

| 项 | 结果 |
| --- | --- |
| 启动 | 日志「phone encryption backfill enabled」，9.3 秒启动成功，Flyway 应用 V13 |
| 回填 | `app_user` 30 行：明文 0、有摘要 29、有密文 29、`del:` 占位 1 |
| 新号注册（`13900005555`） | 库中 `phone=enc:9812106`、`phone_hash` 64 位、`phone_cipher` 以 `v1.` 开头；响应 `139****5555` |
| `/api/v1/user/me` | `phone` 为 `139****5555`，非明文 |
| 后台播放明细 | 14 行脱敏号正常；已注销 uid 9812043 的 `phone` 为 null（页面显示 `#uid（已注销）`） |
| 后台订单列表 | 17 条，`139****8447` 等正常脱敏 |
| 库内明文复查 | `SELECT COUNT(*) WHERE phone REGEXP '^1[3-9][0-9]{9}$'` = 0 |

回归：后端默认 314 跑 / 188 跳过，七组门控 314 跑 / 0 跳过，H5 87，后台 73，冒烟 34。

## 用例统计（P6-05 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 314 跑 / 188 跳过 |
| 后端七组门控齐开 | 314 跑 / 0 跳过 |
| H5（vitest） | 87 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |

## 手工验收记录（P6-06 play_log 分区健康检查与自愈，2026-12-12）

接口实测（后端 8080，local，超管令牌）：

| 项 | 结果 |
| --- | --- |
| `GET /api/v1/admin/play-log/partitions` | `existing` 14 个（`p202612`、`p202701`…`p202712`、`pmax`）、`missing: []`、`pmaxPresent: true`、`pmaxHasData: false`、`healthy: true` |
| `POST .../partitions/repair` | 200，返回 `healthy: true`、`missing: []`（补齐 0 个） |
| 运营账号 `POST` | 403 `20007`「没有后台访问权限」 |
| 连续两次 `repair` | `existing` 集合不变，幂等 |

页面实测（`localhost:5174/play-logs`，`admin` 超管）：

| 项 | 结果 |
| --- | --- |
| 健康态 | 一行灰字「分区正常 · 14 个 · 预建至 2027-12 · 每天 04:20 自动维护」；表格 15 条、脱敏号、已注销显示 `#9812043（已注销）` |
| 异常态构造 | 往 `play_log PARTITION (pmax)` 插 2030-01-01 的行（id 9990001、uid 991001）→ 刷新 |
| 异常态页面 | 红色 `el-alert`「播放明细分区异常」+「已经有数据写进兜底分区 pmax，说明此前的月分区缺失」+「立即修复」 |
| 点「立即修复」 | toast「已执行修复，补齐 0 个分区」；状态仍红——`pmax` 里的历史行不搬回月分区 |
| 恢复 | `DELETE FROM play_log WHERE uid=991001` 后刷新，回到灰字健康态，`pmax` 计数 0 |

回归：`./scripts/check.sh --full` 全绿；`./scripts/smoke.sh` 34 项通过。演示数据已由 check.sh 重灌。

## 用例统计（P6-06 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 319 跑 / 192 跳过 |
| 后端七组门控齐开 | 319 跑 / 0 跳过 |
| H5（vitest） | 87 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |

## 手工验收记录（P6-07 密钥校验 / P6-08 看板索引 / P6-09 容器化，2026-12-12）

### P6-07 密钥校验

| 项 | 结果 |
| --- | --- |
| 单测 | 新增 `SecretGuardsTest` 6 条、`PlayConfigTest` 4 条、`PayConfigTest` 4 条，`AuthConfigTest` 2→4 条 |
| local 启动 | 只用 `application.yml` 默认值，正常起 |
| staging 启动（不换密钥） | 失败并报 `yichen.drama.auth.jwt-secret` 仍是占位值；`SERVER_PORT=8099` 单跑确认不污染 8080 |
| 非 local + `YC_PAY_MOCK=true` | 拒绝启动（`PayConfig` 抛 `IllegalStateException`） |

注意：校验发生在数据源初始化之后，验证「拒绝启动」时必须带真实 DB/Redis 连接参数，否则先看到的是连接失败。

### P6-08 看板索引

| 项 | 结果 |
| --- | --- |
| V14 迁移 | 启动日志 `Migrating schema yichen_drama to version "14 - dashboard indexes"`，0.665s |
| `topDramas` EXPLAIN（2 万行演示数据） | `type=range`、`key=idx_play_log_started_drama`、`Using index`（覆盖索引） |
| `playsByDay` EXPLAIN | 仍 `type=ALL`，聚合列多、索引不覆盖，优化器放弃；只扫 7 天分区属预期（设计稿 D-05） |
| 演示数据 | 插入 20000 行验证后已 `DELETE`，`play_log` 回到 16 行、`pmax` 0 行 |

### P6-09 容器化

| 项 | 结果 |
| --- | --- |
| 镜像构建 | `yichen-drama-server:local`、`yichen-drama-h5:local`、`yichen-drama-admin:local` 三个均成功（本机 Docker Hub 不通，基础镜像走本地已有 + `docker.1panel.live` 中转后 tag） |
| `docker compose up -d server h5 admin` | `yc-server` / `yc-h5` / `yc-admin` 均 `Up (healthy)`，端口 18080 / 18081 / 18082 |
| H5 首页 / 深链 | `GET :18081/` 200；`GET :18081/play/9301/1` 200（`try_files` SPA fallback 生效） |
| H5 静态资源 | `GET :18081/covers/9301.jpg` 200 `image/jpeg` |
| 经 nginx 反代接口 | `GET :18081/api/v1/content/dramas?page=1&size=2` 200，返回真实剧列表 |
| 后台经反代 | `POST :18082/api/v1/admin/auth/login` 200，拿到 token |
| 后台首页 | `GET :18082/` 200 |

过程中修掉的两个坑：`YC_XXX: ${YC_XXX:-}` 会传空字符串覆盖 application.yml 默认值（改为 `env_file: .env`）；`STORAGE_ENDPOINT` 在容器里必须用 `host.docker.internal:19000`，写容器名会让浏览器校验失败。

验证完已 `docker compose stop server h5 admin`，只留 MySQL/Redis/RustFS 给本地开发用。

## 用例统计（P6-09 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 335 跑 / 192 跳过 |
| 后端七组门控齐开 | 335 跑 / 0 跳过 |
| H5（vitest） | 87 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |

## 手工验收记录（P7-01 首页榜单，2026-12-12）

接口实测（后端 8080，local，演示数据 3 分类 2 部上线剧）：

| 项 | 结果 |
| --- | --- |
| `GET /api/v1/content/rankings` | `type=hot`、`title=热播榜`；9301「隐婚总裁请签字」rank 1（heat 1200）、9302「重生之我在都市当大佬」rank 2（heat 800） |
| `GET ...?type=new&limit=2` | `title=新剧榜`；按上线时间倒序 9302 → 9301 |
| `GET ...?type=xx` | 回落 `hot`，`title=热播榜` |
| 草稿剧 9303 | 不在任何榜单中 |
| V15 迁移 | 启动后 `drama` 多出 `idx_drama_status_published (status, published_at)` |

页面实测（`localhost:5173/rankings`，内置浏览器）：

| 项 | 结果 |
| --- | --- |
| 底部导航 | 三个 tab：首页 / 榜单 / 我的；在榜单页高亮「榜单」 |
| 热播榜 | 名次 1 金色加粗、2 白色；行内封面 3:4、剧名、副标题、「3 集全」、🔥1200、右侧播放按钮 |
| 切「新剧榜」 | 标题变「新剧榜」，副标题变「按上线时间排序 · 新剧优先」，顺序 9302 → 9301 |
| 点条目 | 跳 `/drama/9302` 详情页正常 |
| 空榜单 | 单测覆盖（`loaded=true`、`items=[]`、无错误），页面文案「榜单还空着，等第一批剧上线」 |

回归：`./scripts/check.sh --full` 全绿（后端 341/0、H5 94、后台 73）；`./scripts/smoke.sh` 34 项通过。

顺带清理：`heatLabel` 之前在首页和搜索页各写一份，抽到 `utils/heat.ts`，三个页面共用。

## 用例统计（P7-01 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 341 跑 / 195 跳过 |
| 后端七组门控齐开 | 341 跑 / 0 跳过 |
| H5（vitest） | 94 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |

## 手工验收记录（P7-02 剧场页，2026-12-12）

接口实测（后端 8080，local，演示数据 3 分类 6 部剧其中 1 部草稿）：

| 项 | 结果 |
| --- | --- |
| `GET /api/v1/content/theater` | `perCategory=6`；逆袭 2 部（9301 heat1200 → 9302 800）、甜宠 2 部（9304 1500 → 9305 600）、悬疑 1 部（9306 950） |
| 草稿 9303 | 不在任何区块；`甜宠` 的 total 只算上线剧 |
| `perCategory=1` | 每块只回 1 部，`perCategory` 回显 1 |
| `perCategory=99` | 夹到 12 |
| 分类顺序 | 按 `category.sort`：逆袭 → 甜宠 → 悬疑 |

页面实测（`localhost:5173/theater`，内置浏览器）：

| 项 | 结果 |
| --- | --- |
| 底部导航 | 四 tab：首页 / 剧场 / 榜单 / 我的；剧场页高亮「剧场」 |
| 区块 | 三个分类，每个标题 + 横滑卡片（3:4 封面、右下「N 集全」角标、剧名两行截断） |
| 卡片点击 | 进 `/drama/9301` 详情 |
| 「查看全部」 | 仅当 `total > 已露出数` 时出现；当前演示数据每类 ≤2 部，故不出现（`perCategory=1` 时接口层已验证会出现） |
| 首页深链 | 打开 `/?categoryId=2`，首页预选「甜宠」并只显示 2 部（1500、600） |

回归：`./scripts/check.sh --full` 全绿（后端 343/0、H5 100、后台 73）；`./scripts/smoke.sh` 34 项通过。

演示数据（`scripts/seed_demo.sql`）从 3 部扩到 6 部（1 草稿），新增 9304「闪婚老公是首富」、9305「萌宝来袭：爹地宠上天」（甜宠）、9306「午夜来电」（悬疑）与三张封面（生图后压到 77–84KB）。

## 手工验收记录（P7-03 播放页交互，2026-12-12）

后端零改动，只验前端（`localhost:5173/play/9301/1`，内置浏览器，演示视频 4 秒）：

| 项 | 结果 |
| --- | --- |
| 右侧竖列 | 分享 / 追剧 / 选集 / 倍速；追剧 ☆ ↔ ★ 切换 |
| 追剧落库 | 点击后 `favorite` 表新增记录；刷新页面仍显示 ★ 已追 |
| 未登录追剧 | 跳 `/login?redirect=/play/9301/1` |
| 播完倒计时 | 「即将播放第 2 集」+ 3→2→1 递减 |
| 取消倒计时 | 浮层消失且不跳集（等 10 秒确认） |
| 立即播放 | 立刻切下一集 |
| 进度条点击 | 点中点 → 2.049s / 4.097s |
| 进度条拖动 | 拖到 44% → 1.79s（目标 1.81s） |
| 分享 | 复制当前集链接，提示「链接已复制」 |

新增单测：`seek.test.ts` 9、`useAutoplayCountdown.test.ts` 5、`clipboard.test.ts` 4。H5 全量 100 → 118，`vue-tsc` 无错。

## 用例统计（P7-03 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 343 跑 / 197 跳过 |
| 后端七组门控齐开 | 343 跑 / 0 跳过 |
| H5（vitest） | 118 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |

## 手工验收记录（P7-04 限流与 lint，2026-12-12）

限流（真 Redis，`-Dyc.it.redis=true`，阈值覆盖成 2/分）：

| 项 | 结果 |
| --- | --- |
| 超阈值 | 第 3 次 `429`，`{"code":10002,"message":"请求太频繁，请 40 秒后再试"}` |
| 接口隔离 | `/content/dramas` 打满后 `/content/rankings` 仍 200 |
| 路径 id 归一 | `/dramas/900001`、`/900002` 之后，`/900003` 直接被拦 |
| uid 隔离 | A 的 token 打满，B 的 token 仍 200 |
| 真实后端 | 重启 8080 后 `yc:v1:rate:*` 正常写入；手工把窗口计数推到 10 万，`curl` 得到上面的 429，删键即恢复 |

lint 与 CI：

| 项 | 结果 |
| --- | --- |
| H5 `npm run lint` | 0 error / 0 warning |
| 后台 `npm run lint` | 0 error / 0 warning |
| `scripts/check.sh` | 已加入两个前端的 lint 步骤 |
| `.github/workflows/ci.yml` | web job 变为「`npm ci` → lint → test → build」；`web-admin` 补了 lockfile，不再被 guard 跳过 |

本轮修掉的既有问题：`env.d.ts` 的空对象类型（两个前端）、`useSearch.test.ts` 未用参数、`PlayView.vue` 死代码 `isLast`、`EpisodeTable.vue` 未用的 `props`、`DramaListView.vue` 未用的 `useRoute`。

回归：`./scripts/check.sh --full` 等价执行（后端七组门控 `356 跑 / 0 跳过 / 0 失败` + 两个前端 lint/类型/单测/构建全绿）；`./scripts/smoke.sh` 34 项通过。

## 用例统计（P7-04 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 356 跑 / 201 跳过 |
| 后端七组门控齐开 | 356 跑 / 0 跳过 |
| H5（vitest） | 118 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |
| 前端 lint | H5 与后台均 0 error |

## 手工验收记录（P7-05 封面 WebP，2026-12-12）

| 项 | 结果 |
| --- | --- |
| 六张封面体积 | 712KB → 240KB，单张 31–54KB（目标 <60KB） |
| 首页 | 5 张 `currentSrc` 均为 `*.webp`，`<picture>` 5 个 |
| 剧场页 | 三区块封面显示正常，无变形 |
| 兜底 | 有 `coverUrl` 时不拼 webp 后缀；无 coverUrl 时 jpg + webp 双份 |

新增单测 `poster.test.ts` 4 条，H5 全量 118 → 122。

## 用例统计（P7-05 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 356 跑 / 201 跳过 |
| 后端七组门控齐开 | 356 跑 / 0 跳过 |
| H5（vitest） | 122 |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |
| 前端 lint | H5 与后台均 0 error |

## 手工验收记录（D-03 详情页付费集跳转）

| 场景 | 结果 |
| --- | --- |
| 已登录（13900008888，余额 60）点第 2 集（30 金币） | 进 `/play/9301/2`，弹「本集需 30 金币解锁 · 余额 60 金币」+ 解锁按钮 |
| 清登录态后点第 2 集 | 跳 `/login?redirect=/drama/9301` |
| 点第 1 集（免费） | 直接进 `/play/9301/1` |
| 界面 | 播放页竖列分享 / 追剧 / 选集 / 倍速，底部「选集 · 更新中 · 全 3 集」 |

修复前已登录点付费集停在详情页显示「金币功能在 P4 上线」。新增 `DramaView.test.ts` 3 条路由用例，H5 全量 122 → 125（18 文件）。

## 用例统计（D-03 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 356 跑 / 201 跳过 |
| 后端七组门控齐开 | 356 跑 / 0 跳过 |
| H5（vitest） | 125（18 文件） |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |
| 前端 lint | H5 与后台均 0 error |
| 文档自检 | 设计稿 44 份，索引完整、内链有效 |

## 手工验收记录（P8-01 短信通道）

| 场景 | 结果 |
| --- | --- |
| local 启动 | `sms channel is MOCK` 警告一条，应用正常起 |
| 发码（13900007777） | 接口 200 返回 debugCode，日志 `[mock sms] phone=139****7777 code=…`，号码已脱敏 |
| HTTP 通道（单测桩） | 200 成功、500×2 后 200 重试成功、持续 503 抛 `20008`、无地址直接报错、正文转义、默认模板 |
| 启动校验 | 非 local + Mock、Mock 关无地址、正文缺 `{code}` 三种情形均拒绝启动 |

新增 11 条用例，后端默认 356 → 367 跑 / 202 跳过。

## 用例统计（P8-01 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 367 跑 / 202 跳过 |
| 后端七组门控齐开 | 367 跑 / 0 跳过 / 0 失败 |
| H5（vitest） | 125（18 文件） |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |
| 前端 lint | H5 与后台均 0 error |
| 文档自检 | 设计稿 46 份，索引完整、内链有效 |

## 手工验收记录（P8-02 监控与告警）

| 场景 | 结果 |
| --- | --- |
| 无密钥访问 `/api/v1/system/metrics` | 403（`20007 指标接口未开启`口径：密钥未带） |
| 错密钥 | 403，日志 `code=20007 msg=指标接口密钥错误` |
| 正确密钥 | 200 返回快照：`httpTotal/httpErrors/httpSlow`、转码两项、`reconcileDiffs/reconcileBizDate`、`at`、`alerts` |
| 造一条对账差异（`reconcile_run.diffs=2`） | 接口 `alerts` 立刻出现 `RECONCILE_DIFF / CRITICAL / 发现 2 条差异` |
| 等 14:20 的定时任务 | 日志 `ERROR [no-trace] [scheduling-1] c.y.d.common.observe.AlertNotifier - [alert][RECONCILE_DIFF] 最近一次对账（2026-12-11）发现 2 条差异，需人工核对` |
| 还原 `diffs=0` | 接口 `alerts=[]`，下个周期不再推送 |

新增 20 条用例（单测 17 + 集成 3），后端默认 367 → 387 跑 / 205 跳过。

## 用例统计（P8-02 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 387 跑 / 205 跳过 |
| 后端七组门控齐开 | 387 跑 / 0 跳过 / 0 失败 |
| H5（vitest） | 125（18 文件） |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |
| 前端 lint | H5 与后台均 0 error |
| 文档自检 | 设计稿 47 份，索引完整、内链有效 |

## 手工验收记录（P8-03 备份与恢复演练）

| 场景 | 结果 |
| --- | --- |
| `./scripts/backup.sh` | `backups/yichen_drama-20261212-142543.sql.gz`，24K，17 张表（含 `flyway_schema_history`） |
| `./scripts/restore_drill.sh` | 17 张表逐行打印源库/备份行数，全部一致；末行「演练通过…临时库已删除」 |
| 损坏文件（非 gzip） | `exit=1`，提示「文件损坏，gzip 校验不通过」 |
| `DISK_MAX_PERCENT=1` | `exit=1` |
| `BACKUP_DIR=/tmp/yc-no-such-dir` | `exit=1` |
| `./scripts/disk_check.sh` 正常 | 磁盘 63%、最新备份 0 小时前、库 1.7MB，`exit=0` |
| `./scripts/check.sh --full` | 全链路 exit=0，备份段自动串在灌数据之后 |

## 用例统计（P8-03 后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 387 跑 / 205 跳过 |
| 后端七组门控齐开 | 387 跑 / 0 跳过 / 0 失败 |
| H5（vitest） | 125（18 文件） |
| 后台（vitest） | 73 |
| 接口冒烟 | 34 |
| 运维脚本 | 备份 / 演练 / 磁盘检查 3 个，失败路径 3 条退出码已验 |
| 前端 lint | H5 与后台均 0 error |
| 文档自检 | 设计稿 48 份，索引完整、内链有效 |

## 手工验收记录（P8-04 生产初始化与清场）

| 场景 | 结果 |
| --- | --- |
| `purge_demo_data.sh` 预览 | 7 张表行数（play_log 44、play_record 33、unlock_record 27、favorite 27、episode 10、drama 6，共 147 行），提示 `--yes` |
| `purge_demo_data.sh --yes` | 删除 → 清 29 个 `yc:v1:heat:*` 键 → 复查「演示数据已全部移除」 |
| 再跑一次 | 「没有演示数据，不需要清理」，exit=0（幂等） |
| `preflight.sh` 用仓库占位 `.env` | 10 项 ✗、3 项 ✓、1 项 –，exit=1 |
| `preflight.sh` 用随机密钥 + 已清场库 | 14 项全过，exit=0 |
| 清场后重灌 `seed_demo_data.sh` | 6 部剧 / 13 集与演示行为数据恢复，前端可正常访问 |

## 用例统计（CI 接集成测试后）

| 套件 | 数量 |
| --- | --- |
| 后端默认 | 403 总 / 205 跳过 / 196 执行 / 0 失败 |
| 后端七组门控齐开 | 403 跑 / 0 跳过 / 0 失败（JDK 21 + TZ=UTC 下实跑，2 分 31 秒） |
| H5（vitest） | 131（19 文件） |
| 后台（vitest） | 75（10 文件） |
| 接口冒烟 | 34 |
| 运维脚本 | 备份 / 演练 / 磁盘 / 自检 / 清场 / 演示媒体 6 个，成功与失败路径均已手验 |
| 前端 lint | H5 与后台均 0 error |
| 文档自检 | 设计稿 49 份，索引完整、内链有效 |
