# P19-02 play_log 过期分区归档

- 状态：已完成（2026-12-17）
- 前置：P3-07 播放明细与分区、P6-06 分区健康检查与自愈
- 范围：过期分区删除前导出到对象存储、归档台账、行数/校验和对账、只读查询接口与后台状态提示
- 不含：在线一键恢复、冷存储生命周期、跨区复制、归档文件加密

## 一、要解决的问题

P6-06 让分区维护能自愈，但它只管「缺了补、到期删」。到期删这一半是**不可逆的物理删除**：

1. `retentionMonths = 6` 是容量约束，不是「6 个月前的播放明细没有价值」的结论。内容运营回看半年前的完播曲线、处理版权或分成争议时，第一手依据就是 `play_log`。
2. `ALTER TABLE play_log DROP PARTITION p202606` 执行完，数据不在任何备份里（本项目的备份只覆盖库结构 + 最近的业务表，不覆盖按月的明细分区）。
3. 删除发生在每天 04:20 的定时任务里，静默、无人确认。今天还在的分区，明天可能就没了。

要补的不是「别删」（磁盘会撑爆），而是「**删之前留一份可追溯的、能被重新加载的副本**」。

## 二、关键决策

| 编号 | 议题 | 结论 | 理由 |
| --- | --- | --- | --- |
| D-01 | 归档形态 | NDJSON + gzip，一行一条完整行，key 为 `archive/play_log/pYYYYMM/<epochMillis>.ndjson.gz` | 不做事后解析依赖：`zcat x.gz \| grep` 就能查，`LOAD DATA` 与批量 INSERT 都能吃。列式格式（Parquet）压缩率更好，但要引入新依赖和 schema 演进问题，收益不抵成本 |
| D-02 | 先归档还是先删 | **归档成功才删**；归档失败则整月跳过删除，记 error，第二天重试 | 多留一个月分区只花几百 MB，丢一个月明细不可恢复。顺序错了，后面所有对账都没意义 |
| D-03 | 一致性 | 导出前 `COUNT(*)`，导出时按 `id` 升序流式写，导出行数必须等于该计数，且落 sha256 | 过期分区早于当前月 6 个月，不再有新写入；同一条连接内先计数后读，偏差只可能来自人工删除，记 error 即可 |
| D-04 | 台账 | 新表 `play_log_archive`：`month / object_key / row_count / byte_size / sha256 / status / fail_reason / created_at`，唯一键 `(month, object_key)` | 归档存在性不能靠「对象存储里有没有这个 key」判断——查对象存储比查库慢，且后台要能直接列出来 |
| D-05 | 幂等 | 同月已有 `SUCCEEDED` 记录则跳过导出，直接允许删；上次 `FAILED` 则重新导出，新记录新 key | 定时任务一天跑一次，失败后重试必须能收敛；覆盖旧对象会让「已归档成功」的记录指向不存在的内容 |
| D-06 | 队列与线程 | 归档在分区维护的同一线程里串行执行，一次最多处理 3 个过期分区，剩余留到下一轮 | 一个月的明细可能几十万行，串行导出已足够（gzip 压缩后通常 < 20 MB）；限量避免某次维护跑几十分钟把 DDL 锁时间拖长 |
| D-07 | 可见性 | `GET /api/v1/admin/play-log/archives?limit=` 只读；播放明细页状态条追加一行「最近归档 pYYYYMM · N 行 · 12.3 MB」 | 归档是运维动作，但「历史还在不在」运营也会问。复用已有的状态条，不新开页面 |
| D-08 | 恢复 | 不做在线恢复接口，只在 `docs/09-运维手册` 写清「下载 → 建临时表 → 校验行数 → 回灌」四步命令 | 恢复是事故流程，做成按钮点错就会把半年前的重复行灌进在线表；命令 + 行数校验让人慢一步、看一眼 |
| D-09 | 失败归因 | `fail_reason` 存截断到 500 字的异常摘要，完整栈进日志 | 后台只需要知道「上传失败」还是「行数不符」，排查靠日志 |

## 三、改动清单

**后端**

| 文件 | 改动 |
| --- | --- |
| `server/src/main/resources/db/migration/V19__create_play_log_archive.sql` | 新建台账表 |
| `media/playback/domain/PlayLogArchive.java` | 台账行记录 |
| `media/playback/service/PlayLogArchiveService.java` | 导出、校验、上传、写台账、判断「本月是否已归档」 |
| `media/playback/service/PlayLogPartitionService.java` | `dropExpired` 改为逐个分区「先归档、成功再删」；返回结果带上本轮归档月份与跳过原因 |
| `insight/admin/api/AdminInsightController.java` | 新增 `GET /play-log/archives` |
| `media/playback/domain/PlayLogArchiveRules.java` | 月份 → 分区名、文件名、key 的纯函数，便于单测 |

**前端**

| 文件 | 改动 |
| --- | --- |
| `web-admin/src/api/admin.ts` | 归档列表接口 |
| `web-admin/src/views/.../PlayLogsView.vue` | 状态条追加归档摘要（正常时一行小字，归档失败时橙色） |

**文档**：`docs/design/README.md`、`CHANGELOG.md`、`docs/14-项目状态.md`、`docs/09-运维手册`（恢复步骤）、`README.md`（工程质量表若涉及）。

## 四、测试与验证

1. 单测 `PlayLogArchiveRulesTest`：分区名 ↔ 月份 ↔ key 的双向映射、非法输入。
2. 集成测试 `PlayLogArchiveServiceIT`（Testcontainers MySQL + 真 RustFS）：插入跨两个月的数据 → 触发维护 → 断言对象存在、行数与 sha256 与库内一致、台账 `SUCCEEDED`、过期分区已删。
3. 失败路径：把存储 key 前缀配成不存在的 bucket → 断言分区**没有**被删、台账 `FAILED`、`fail_reason` 非空。
4. 幂等：连续触发两次维护 → 第二次不再产生新对象，分区仍被删。
5. 接口测试：运营可读、未登录 401。
6. 手工验收：后台播放明细页看到归档行；`zcat` 解归档文件抽查首尾行。

## 五、本轮不做

- 在线一键回灌（D-08）
- 归档文件的加密与签名校验（RustFS 在内网，权限靠 bucket policy）
- 归档保留策略（归档本身暂不设 TTL，量级是每月一个几十 MB 的对象）
- 历史已删分区的追补（删了就没了，不假装能补）

## 六、验收

| 检查项 | 结果 |
| --- | --- |
| 单测 `PlayLogArchiveRulesTest`（4 条） | 通过：月份/分区名映射、key 前缀归一、失败摘要截断与空 message 兜底 |
| 单测 `PlayLogPartitionArchiveTest`（3 条） | 通过：全部失败时一次 `DROP PARTITION` 都没执行；部分成功只删成功那个月；预算 1 时第二个过期分区不动 |
| IT `PlayLogArchiveIntegrationTest`（3 条，真 MySQL + 真 RustFS） | 通过，27.9 秒。成功路径：对象存在、字节数与台账一致、解压两行、`finished`/`startedAt` 正确、分区已删；幂等：已有 `SUCCEEDED` 时不再产生记录；列表：倒序且行数正确 |
| 回放验证（改坏必红） | 把 `dropExpired` 改成不调归档直接删，IT 红在「台账查不到 SUCCEEDED」（`EmptyResultDataAccessException: expected 1, actual 0`）；恢复后重新全绿 |
| 接口 | 超管登录后 `GET /api/v1/admin/play-log/archives?limit=5` 返回 `code=0`，空库返回 `[]` |
| 后台 | 播放明细页状态条显示「最近归档 2026-06（123,456 行）」；把台账改成 `FAILED` 后出现橙色「过期分区归档失败，已暂停删除」+ 分区名、原因、重试说明 |
| 文档 | 设计稿索引、CHANGELOG 目录与正文、`docs/14` 阶段表、`docs/09` 运维手册恢复步骤 |
| `./scripts/check.sh` | 全绿（见 CHANGELOG 记录的条数） |

**已知限制**

- 归档文件不加密、不设 TTL：RustFS 在内网，权限靠 bucket policy；量级是每月一个几十 MB 的对象，暂不需要生命周期策略。
- 恢复靠命令（D-08），不做在线按钮。
- 已被删除的历史分区无法追补——这一版只保证「从上线之后到期的不再丢」。