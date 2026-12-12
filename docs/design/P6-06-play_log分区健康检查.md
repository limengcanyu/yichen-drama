# P6-06 play_log 分区健康检查与自愈

- 状态：已完成（2026-12-12）
- 前置：P3-07 播放明细与分区
- 范围：分区缺口与 `pmax` 兜底的每日检查、异常日志、后台可见状态、超管手动修复
- 实现：`PlayLogPartitionService`、`PlayLogPartitionRules.health`、`AdminPartitionResp`、`PlayLogsView` 状态条
- 不含：告警通道（短信/企微）、Prometheus 指标、自动重建 `pmax`、多实例分布式锁

## 一、要解决的问题

`play_log` 按月分区，`pmax` 是兜底分区。这套结构的风险不在平时，在**没人看的时候**：

1. 分区维护任务挂在「每月 1 日 04:20」。如果那天 DDL 失败（锁超时、权限变更、迁移账号密码轮换），下一次机会是 30 天后。
2. 期间新数据不报错，全部静默落进 `pmax`——写入成功、接口 200、看板数字照常，只是那张「兜底表」在偷偷变大。
3. 等有人发现，`pmax` 里可能已经堆了几个月份、上百万行。补分区要 `REORGANIZE PARTITION`，得把这些行搬进新分区，锁表时间跟数据量成正比。

一句话：**故障是静默的，代价是滞后的**。要补的不是「更强的分区逻辑」，是「坏了立刻知道、并且自己能修」。

## 二、关键决策

| 编号 | 议题 | 结论 | 理由 |
| --- | --- | --- | --- |
| D-01 | 检查频率 | 每月一次改为**每天** 04:20 跑同一套幂等维护 | 维护本身是幂等的（缺就补、过期就删），跑一次的成本是一条 `information_schema` 查询 + 一次 `LIMIT 1` 探测。把失败窗口从 30 天压到 1 天，代价几乎为零 |
| D-02 | `pmax` 是否为空 | 用 `SELECT 1 FROM play_log PARTITION (pmax) LIMIT 1` 探测，**不用 COUNT** | `pmax` 里正好是「数据最多」的时候，COUNT 会全扫兜底分区，监控自己变成慢查询。存在性探测 O(1)，够用 |
| D-03 | `pmax` 非空时是否拒绝写入 | **不拒绝**，只报 error | 宁可数据进兜底分区（还能查、能补回月分区），也不能丢播放明细。拒绝写入等于把「分区没建」升级成「数据丢失」 |
| D-04 | `pmax` 缺失（被手工删了） | 报 error，**不自动重建** | 重建 `pmax` 要把所有已建分区重新 `REORGANIZE`，风险远大于收益；这种状态需要人看一下 |
| D-05 | 可见性 | 后台「播放明细」页顶部一条状态条 + `GET /admin/play-log/partitions` | 运维问题要让运营也能一眼看到，不必等开发查日志。状态条正常时不打扰（一行小字），异常时红色 + 可点修复 |
| D-06 | 手动修复 | `POST /admin/play-log/partitions/repair`，**仅超管** | 每日任务会自愈，但「今天已经出事了，不想等到明天 04:20」是真实场景。DDL 风险高，只给超管 |
| D-07 | 健康判定 | `pmax` 存在 + `pmax` 空 + 未来 `aheadMonths` 个月分区齐全 = 健康 | 三个条件对应三种真实故障：结构被破坏、数据已漏、未来要漏 |
| D-08 | 告警 | 只打 `log.error`（含缺口月份与 `pmax` 状态），不接告警通道 | 项目还没有任何告警基础设施；先保证「日志里能搜到、后台能看见」，接通道是独立任务 |

## 三、接口

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/play-log/partitions` | 后台令牌（超管 + 运营） | 返回分区现状与健康判定，只读，不触发 DDL |
| POST | `/api/v1/admin/play-log/partitions/repair` | **仅超管** | 立即跑一次维护（补缺 + 删过期），返回修复后的状态 |

响应（`AdminPartitionResp`）：

```json
{
  "table": "play_log",
  "existing": ["p202609", "p202610", "p202611", "p202612", "p202701", "p202702", "p202703", "pmax"],
  "missing": [],
  "pmaxPresent": true,
  "pmaxHasData": false,
  "aheadMonths": 3,
  "retentionMonths": 6,
  "healthy": true,
  "checkedAt": 1797043200000
}
```

`healthy=false` 的三种形态：

| 现象 | 含义 | 处理 |
| --- | --- | --- |
| `pmaxPresent=false` | 兜底分区被删 | 人工介入（`ALTER TABLE ... ADD PARTITION` 需重建边界） |
| `pmaxHasData=true` | 已有数据漏进兜底 | 点「立即修复」补分区，`REORGANIZE` 会把数据搬回月分区 |
| `missing` 非空 | 未来分区缺失 | 点「立即修复」，几秒内补齐 |

## 四、实现

```
PlayLogPartitionService
  ├─ status()      读 information_schema + pmax 探活 → AdminPartitionResp（纯查询，无 DDL）
  └─ maintain()    补缺分区（升序 reorganize pmax）+ 删过期分区 + 结果 unhealthy 时 log.error

PlayLogPartitionJob（@Scheduled 每天 04:20）→ service.maintain()
AdminInsightController
  ├─ GET  /play-log/partitions          → service.status()
  └─ POST /play-log/partitions/repair   → @SuperOnly → service.maintain(); return status()
```

`PlayLogPartitionRules.health(missing, pmaxPresent, pmaxHasData)` 做成纯函数，判定逻辑可单测、不依赖数据库。

## 五、页面

`web-admin` 播放明细页顶部：

- 健康：一行灰色小字「分区正常 · 8 个 · 下次预建至 2027-03」，不占视觉重点。
- 异常：红色 `el-alert`，「有 2 个月份分区缺失，数据正在写入兜底分区」+「立即修复」按钮（仅超管可见）。
- 修复结果：toast「已修复，补齐 2 个分区」并刷新状态。

## 六、测试

| 用例 | 类型 | 断言 |
| --- | --- | --- |
| 健康判定三态 | 单元 | 全齐且 pmax 空 → healthy；缺月份 → 不健康；pmax 有数据 → 不健康；pmax 缺失 → 不健康 |
| 缺口文案 | 单元 | 缺失月份按升序输出、跨年连续 |
| `statusReportsHealthy` | 集成（需 MySQL） | 现网分区齐全时 `healthy=true`、`missing` 为空、`pmaxHasData=false` |
| `detectsPmaxData` | 集成 | 往 `pmax` 插一条 2030 年的行 → `pmaxHasData=true`、`healthy=false`；删掉后恢复 |
| `repairCreatesMissing` | 集成 | 手工 drop 一个月分区（若存在）→ 调 `maintain()` → 分区补回；不便构造时跳过并注明 |

## 七、不做

- **告警通道**：短信/企微/邮件都要基础设施，先让日志和后台页面承担。
- **Prometheus 指标**：单体应用没有采集端，指标没人消费。
- **自动重建 `pmax`**：风险大于收益，见 D-04。
- **多实例分布式锁**：当前单机部署；多实例时每日维护会并发跑 DDL，需要先加锁，属于部署形态变化后再做的事。

## 八、验收记录（2026-12-12）

接口实测（后端 8080，local，超管令牌）：

| 项 | 结果 |
| --- | --- |
| `GET /admin/play-log/partitions` | `existing` 14 个（`p202612`、`p202701`…`p202712`、`pmax`）、`missing: []`、`pmaxPresent: true`、`pmaxHasData: false`、`healthy: true` |
| `POST .../repair` | 200，返回同结构且仍 `healthy: true`（`missing` 为空，补齐 0 个） |
| 运营账号 `POST` | 403 `20007`「没有后台访问权限」 |
| 连续两次 `repair` | `existing` 集合不变，幂等 |

页面实测（`localhost:5174/play-logs`，`admin` 超管）：

| 项 | 结果 |
| --- | --- |
| 健康态 | 顶部一行灰字「分区正常 · 14 个 · 预建至 2027-12 · 每天 04:20 自动维护」，不抢视觉，表格 15 条正常 |
| 异常态 | 往 `pmax` 插一条 2030-01-01 的行（id 9990001）后刷新 → 红色 `el-alert`「播放明细分区异常」+「已经有数据写进兜底分区 pmax，说明此前的月分区缺失」+「立即修复」 |
| 点「立即修复」 | toast「已执行修复，补齐 0 个分区」；**状态仍红**（`pmax` 里的历史行不搬回），与 D-07 的口径一致 |
| 清掉 2030 行后刷新 | 恢复灰字健康态 |

回归：后端默认 319 跑 / 192 跳过，七组门控 319 跑 / 0 跳过，H5 87，后台 73，冒烟 34，`check.sh --full` 全绿。演示数据已清（`DELETE FROM play_log WHERE uid=991001`，`pmax` 计数 0）。

遗留：`pmax` 里已有的历史行不会搬回月分区，也没有「清空 `pmax`」入口——真要处理得人工确认后用 `REORGANIZE` 重建，属于运维手段，不进页面。