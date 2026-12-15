import { describe, expect, it } from 'vitest'

import { APP_META } from './about'

/**
 * 版本号来源守卫。
 *
 * 曾经「我的」页写 v0.1.0、后台写 v1.6.0、后端 pom 还是 0.1.0，三个号码各说各话。
 * 现在版本只认仓库根目录的 VERSION，构建时由 vite 注入 __APP_VERSION__；
 * 这里盯住 about.ts 别又退回手写（真正的一致性由 scripts/check_version.sh 保证）。
 */
describe('应用元信息', () => {
  it('版本号是构建注入值，格式为 x.y.z', () => {
    // 单测跑在 vite-node 下 define 不生效，about.ts 会落到占位值 0.0.0-test
    const injected = typeof __APP_VERSION__ === 'string' ? __APP_VERSION__ : '0.0.0-test'
    expect(APP_META.version).toBe(injected)
    expect(APP_META.version).toMatch(/^\d+\.\d+\.\d+/)
  })

  it('内测标识与运营主体仍在', () => {
    expect(APP_META.buildLabel).toBe('内测版')
    expect(APP_META.operator).not.toBe('')
    // 备案号留空时关于页整行不展示
    expect(APP_META.icp).toBe('')
    expect(APP_META.copyright).toContain('2026')
  })
})