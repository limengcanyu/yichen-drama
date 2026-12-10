# 测试记录

范式与红线见 [docs/08-测试规范](docs/08-测试规范.md)，本文只记录当前状态与用例清单。

## 环境

- JDK 25 运行时，编译目标 release 21（与本机一致，CI 用 21）
- 单测不依赖数据库与容器，`./mvnw test` 可直接跑
- 集成测试（Testcontainers）在 P1 首个组件引入时补齐

## 当前用例清单

| 用例 | 层级 | 覆盖点 | 文件 |
| --- | --- | --- | --- |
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

## 执行结果

```
默认：Tests run: 13, Failures: 0, Errors: 0, Skipped: 2
集成：Tests run: 2,  Failures: 0, Errors: 0, Skipped: 0   （-Dyc.it.storage=true）
```

集成用例在 CI 默认跳过（`@EnabledIfSystemProperty`），本地跑了才证明链路成立。

## 已知未覆盖项

| 项 | 原因 | 计划 |
| --- | --- | --- |
| Flyway 迁移脚本正确性 | P0 只用手工验证（已建出 `app_user`） | P1 转码任务表落地时一并改为 Testcontainers 自动化 |
| 全局异常兜底分支（未知异常） | 需构造触发 500 的场景 | P1 |
| 前端构建 | 依赖尚未 `npm install` | P2 前补齐 lock 文件，CI 自动接管 |
| 大文件分片上传 | 本步只做单次 PUT | P6 前按需要补 |

## 手工验收记录（P0）

| 项 | 结果 |
| --- | --- |
| `docker compose up -d` 三件套健康 | 通过（yc-mysql / yc-redis / yc-rustfs 均 healthy） |
| Flyway 自动建表 | 通过（`app_user` + `flyway_schema_history`） |
| `GET /api/v1/system/info` | 200，返回版本 0.1.0 与 traceId |
| `GET /actuator/health` | `{"status":"UP"}` |
| RustFS S3 端口 | 匿名请求返回标准 S3 `AccessDenied`，协议正常 |