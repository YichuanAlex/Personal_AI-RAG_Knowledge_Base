import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import dayjs from 'dayjs'
import 'dayjs/locale/zh-cn'
import WinDesignNext from 'win-design-next'
import 'element-plus/dist/index.css'
import 'win-design-next/dist/index.css'
import './style.css'
import './theme/element-plus.css'
import 'agentrt-chat/dist/agentrt-chat.css'
import App from './App.vue'
import router from './router'

dayjs.locale('zh-cn')

createApp(App)
  .use(createPinia())
  .use(router)
  .use(WinDesignNext)
  .use(ElementPlus, { locale: zhCn })
  .mount('#app')
