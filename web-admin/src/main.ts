import { createApp } from 'vue'
import { createPinia } from 'pinia'
// 组件由 unplugin 按需注入，这里只补「模板里扫不到」的三样：
// 1) ElMessage / ElMessageBox 是函数式调用，样式得手动带进来；
// 2) v-loading 是指令，resolver 不解析（17 处表格都靠它显示加载态），
//    所以显式注册一次并带上 loading 的样式，否则表格加载时什么都不显示。
import { ElLoading } from 'element-plus'
import 'element-plus/es/components/message/style/css'
import 'element-plus/es/components/message-box/style/css'
import 'element-plus/es/components/loading/style/css'
import App from './App.vue'
import router from './router'
import './styles/admin.css'

const app = createApp(App)
app.directive('loading', ElLoading.directive)
app.use(router)
app.use(createPinia())
app.mount('#app')
