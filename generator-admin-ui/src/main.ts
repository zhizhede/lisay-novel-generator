import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import ElementPlus from 'element-plus'
import 'element-plus/dist/index.css'

// NSG 设计系统：先 Tokens，再 Element Plus 覆写，再弹窗规范，最后业务样式
import './assets/theme/tokens.css'
import './assets/theme/element-overrides.css'
import './assets/theme/dialog.css'
import './assets/main.css'

const app = createApp(App)
app.use(router)
app.use(ElementPlus)
app.mount('#app')