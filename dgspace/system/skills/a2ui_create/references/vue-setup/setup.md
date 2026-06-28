# 安装与使用

## 安装

```bash
npm i win-design-a2ui-vue win-design-next --registry http://172.16.9.57:8081/repository/npm-group/
```

## Vue 3 接入

```ts
import { createApp } from 'vue'
import { provideA2UI, DEFAULT_CATALOG } from 'win-design-a2ui-vue'
import WinDesignNext from 'win-design-next'
import 'win-design-next/dist/index.css'

const app = createApp(App)
app.use(WinDesignNext)
provideA2UI({ catalog: DEFAULT_CATALOG, theme: {} })
```

## 处理 JSON 消息

- **推荐对接后端**：`processor.processMessages2(...)` — 见 [processor-api.md](processor-api.md)
- **Agent 流式推送**：`processor.processMessages(...)` — 见 [event-listener.md](event-listener.md)

官网：http://wued.winning-health.com.cn:8088/win-design-a2ui-vue/
