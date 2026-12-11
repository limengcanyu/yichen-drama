# P5-01 后台账号与 RBAC 基础

- 状态：已完成（2026-12-11）
- 前置：P2/P3/P4 用户侧完成
- 范围：`admin_user` 表、密码哈希、后台登录、后台令牌、后台身份上下文、操作日志表

## 一、目标

观众端已经闭环，P5 要让运营能进后台建剧、上架、看数据。后台和观众端是两类身份，必须物理隔开：不同表、不同令牌、不同拦截器。本组件只做「谁能进后台」，不做具体业务，业务在 P5-02 起接。

## 二、账号与角色

- 账号存在独立表 `admin_user`，`username` 唯一，密码只存 PBKDF2-SHA256 哈希（JDK 自带，不引入 Spring Security）。
- 角色先两种：`SUPER_ADMIN`（全权，含建账号）、`OPERATOR`（内容运营）。角色是字符串进库，只增不改。
- 状态 `1 正常 / 2 停用`；停用后令牌立即不可用（每次请求都查库校验状态）。
- 没有注册入口。首个超管由启动引导创建：`YC_ADMIN_USERNAME` / `YC_ADMIN_PASSWORD`，仅当表为空时生效；密码留空则不建，只打日志。

## 三、登录与令牌

- `POST /api/v1/admin/auth/login` 用户名 + 密码；错误统一「账号或密码不正确」，不区分账号不存在与密码错。
- 成功后签发后台令牌：`typ=admin`、`adm`（账号 ID）、`name`、`role`，有效期 8 小时（`yichen.drama.admin.token-ttl`）。
- 后台令牌与观众令牌用同一密钥但 `typ` 不同，互相不能混用：拿观众 token 访问 `/api/v1/admin/**` 一律 401。
- 无 refresh：后台是低频操作，过期重新登录；停用账号、改密码立即生效。
- 每次后台请求都查一次 `admin_user`，确认存在且 `status=1`，角色以库为准而不是令牌里的旧值。

## 四、审计日志

`admin_audit_log` 记「谁、什么时候、对什么、做了什么」：`admin_id`、`admin_name`（冗余）、`action`、`target_type`、`target_id`、`detail`、`ip`。本组件只建表与写入服务，P5-02 的上架/下架会调用它。

## 五、实现

| 文件 | 作用 |
| --- | --- |
| `V9__create_admin_tables.sql` | `admin_user`、`admin_audit_log` |
| `admin/entity/*`、`admin/mapper/*` | 两张表 |
| `admin/domain/AdminRole`、`PasswordHasher` | 角色、PBKDF2 哈希与校验 |
| `admin/config/AdminProperties`、`AdminConfig` | 引导账号、令牌时长 |
| `admin/service/AdminAuthService` | 登录、当前身份、启动引导 |
| `admin/service/AdminAuditService` | 写审计日志 |
| `common/auth/AdminContext`、`AdminAuthFilter`、`AdminInterceptor` | 后台身份上下文与 `/api/v1/admin/**` 守卫 |
| `admin/api/AdminAuthController` | 登录、`me` |

## 六、测试

| 用例 | 覆盖点 |
| --- | --- |
| 哈希与校验 | 同密码两次哈希不同（盐随机）、校验通过、错密码失败、格式不合法返回 false |
| 登录成功 | 返回 token/角色/名称，`last_login_at` 回填 |
| 密码错 / 账号不存在 | 同文案 401，不泄露账号是否存在 |
| 停用账号 | 403，且已签发令牌再用也 403 |
| `me` | 带后台 token 可用；带观众 token 401；不带 401 |
| 观众接口 | 后台 token 访问 `/api/v1/user/me` 401（不能越界） |

## 七、不做

- 注册、找回密码、邮箱验证：后台账号由超管创建。
- refresh token 与多设备管理：后台单点登录即可。
- 细粒度按钮级权限：先按角色在接口层判断，等后台页面齐了再抽权限表。
- 操作日志查询界面：P5 后台页面一起做。

## 八、验收记录（2026-12-11）

- 单元与集成 10 条全绿；`./scripts/check.sh --full` 后端 161 跑 79 跳过（默认）/ 161 跑 0 跳过（七组门控），前端 57 条；`./scripts/smoke.sh` 32 项通过
- 冒烟实测：错密码 401；`admin / yc-admin-dev-2026` 登录返回「易宸超管 SUPER_ADMIN」；`/me` 带后台令牌 200；后台令牌调 `/api/v1/user/me` 401、观众令牌调 `/api/v1/admin/auth/me` 401
- 提交 `247ae13`
