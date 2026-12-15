/** 应用元信息：关于页与合规文案共用一处。
    版本号来自仓库根目录的 VERSION（构建时由 vite 注入），不在这里手写，
    免得后台升到 v1.6.0、H5 还停在 v0.1.0。
    单测跑在 vite-node 下，define 不生效，取占位值——scripts/check_version.sh
    另有守卫，防止这里被写回硬编码版本。 */
const injectedVersion = typeof __APP_VERSION__ === 'string' ? __APP_VERSION__ : '0.0.0-test'

export const APP_META = {
  name: '易宸短剧',
  version: injectedVersion,
  buildLabel: '内测版',
  operator: '易宸短剧（演示项目）',
  supportEmail: 'support@yichen.example',
  /** 正式运营时替换为真实备案号，作品集阶段留空则整行不展示 */
  icp: '',
  copyright: '© 2026 易宸短剧 · 仅供演示'
}