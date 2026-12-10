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

## 执行结果

```
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0
```

## 已知未覆盖项

| 项 | 原因 | 计划 |
| --- | --- | --- |
| Flyway 迁移脚本正确性 | P0 只用手工验证（已建出 `app_user`） | P1 引入 Testcontainers 后改为自动化 |
| 全局异常兜底分支（未知异常） | 需构造触发 500 的场景 | P1 |
| 对象存储预签名 PUT | 需先引入 SDK 与 `ObjectStorage` 接口 | P1 首项 |
| 前端构建 | 依赖尚未 `npm install` | P2 前补齐 lock 文件，CI 自动接管 |

## 手工验收记录（P0）

| 项 | 结果 |
| --- | --- |
| `docker compose up -d` 三件套健康 | 通过（yc-mysql / yc-redis / yc-rustfs 均 healthy） |
| Flyway 自动建表 | 通过（`app_user` + `flyway_schema_history`） |
| `GET /api/v1/system/info` | 200，返回版本 0.1.0 与 traceId |
| `GET /actuator/health` | `{"status":"UP"}` |
| RustFS S3 端口 | 匿名请求返回标准 S3 `AccessDenied`，协议正常 |