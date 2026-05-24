# `agentrt-chatmsg`

Vue 3 版会话消息渲染与页面模块（自 SolidJS 迁移），对外以 TypeScript 库 + Vue 单文件组件形式导出。

## 校验与本地预览

```bash
npm install
npm run typecheck
npm run dev
```

## 在宿主中集成

- **peer 依赖**：`vue@^3.5`。
- **包导出**：`agentrt-chatmsg`（根 API）、`agentrt-chatmsg/render`（`Markdown` / `SessionTurn` / `Message` 等）。
- 在宿主中配置与包内一致的路径别名 `@` 指向**宿主**的 `src` 时，若仍引用到包内以 `@/…` 编写的路径，需通过 Vite/TS 将 `@` 在打包解析到本包或提供兼容 re-export；推荐在宿主中仅通过包**公开导出**消费，不直接深路径引用 `node_modules` 内文件。

## 与 `ihsmdt/frontend` 联调

在业务前端的 `package.json` 中以 `file:../../path/to/agentrt/chatmsg` 或工作区方式依赖本包，安装后运行该前端的 `build`/`typecheck` 与关键会话流冒烟测试，确认 `provide` 的 `i18n`、`SessionData` 等上下文与宿主一致。
