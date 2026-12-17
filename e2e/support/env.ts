/**
 * E2E 环境常量。全部可用环境变量覆盖，默认值对齐 `./scripts/dev.sh` 的本地端口。
 *
 * 为什么不写死在用例里：CI 的 runner 端口是默认值，但本地可能因为 5173 被别的项目占着而漂移到 5176，
 * 那时只要 `YC_H5_URL=http://localhost:5176 ./scripts/e2e.sh` 就能跑，不用改代码。
 */
export const API = process.env.YC_API_URL ?? 'http://localhost:8080'
export const H5 = process.env.YC_H5_URL ?? 'http://localhost:5173'
export const ADMIN = process.env.YC_ADMIN_URL ?? 'http://localhost:5174'

export const ADMIN_USER = process.env.YC_ADMIN_USER ?? 'admin'
export const ADMIN_PASSWORD = process.env.YC_ADMIN_PASSWORD ?? 'yc-admin-dev-2026'

/** 观众端固定测试号：不随机，避免每跑一次就往演示库里塞一个新用户 */
export const VIEWER_PHONE = process.env.YC_E2E_VIEWER_PHONE ?? '19900000001'

/** E2E 造的数据统一带这个前缀，跑前跑后按前缀扫尾 */
export const E2E_PREFIX = 'E2E-'

/** 演示库里已上架的剧，用于专题成员（不能拿 E2E 建的草稿剧，草稿不能加进专题） */
export const PUBLISHED_DRAMA_ID = 9302
export const PUBLISHED_DRAMA_TITLE = '重生之我在都市当大佬'