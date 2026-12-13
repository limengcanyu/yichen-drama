/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<object, object, any>
  export default component
}
/** 构建时由 vite define 注入，来源是 package.json 的 version。 */
declare const __APP_VERSION__: string
