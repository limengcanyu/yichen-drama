import { defineConfig } from '@playwright/test'
import { ADMIN, H5 } from './support/env'

/**
 * 三个 project 对应三个端口：观众端竖屏、后台宽屏、跨端用例从后台起步再跳到 H5。
 *
 * 不起 `webServer`：这套系统的前提是「容器 + 后端 + 两个前端」都在跑，
 * Playwright 只能托管单进程，托管不了 docker compose 与后端，拉起逻辑统一交给 `scripts/e2e.sh`。
 */
export default defineConfig({
  testDir: './tests',
  // 共享一个演示库：并发会让「建了再查」互相看见对方的数据，串行跑 60 秒，不值得省
  workers: 1,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  // 不重试。一是重试必然撞短信 60 秒频控（第二次发码直接被拒，报出来的错跟真实原因无关）；
  // 二是这三条链路本身不抖，真红了要看 trace 而不是靠重跑蒙过去。
  retries: 0,
  timeout: 30_000,
  expect: { timeout: 7_000 },
  reporter: process.env.CI
    ? [['list'], ['html', { open: 'never' }]]
    : [['list'], ['html', { open: 'never' }]],
  outputDir: './test-results',
  use: {
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'off',
    locale: 'zh-CN',
    timezoneId: 'Asia/Shanghai',
  },
  projects: [
    {
      name: 'h5',
      testMatch: /viewer\.spec\.ts/,
      use: {
        baseURL: H5,
        viewport: { width: 390, height: 844 },
        deviceScaleFactor: 2,
        isMobile: true,
        hasTouch: true,
      },
    },
    {
      name: 'admin',
      testMatch: /(admin-to-h5|capability)\.spec\.ts/,
      use: {
        baseURL: ADMIN,
        viewport: { width: 1440, height: 900 },
      },
    },
  ],
})