# agentrt-chat 使用文档

> **npm 包名**：`agentrt-chat`  
> **当前版本**：`0.5.2`  
> **适用对象**：在 Vue 3 应用中嵌入 AgentRT 会话 UI 的前端开发者  
> **更新日期**：2026-06-23

---

## 目录

### 使用指南

- [1. 安装与快速开始](#1-安装与快速开始)
- [2. 基本会话](#2-基本会话)
- [3. 嵌入场景（SPA / 工作台）](#3-嵌入场景spa--工作台)
- [4. 自定义标题栏菜单](#4-自定义标题栏菜单)
- [5. 自定义底部工具栏](#5-自定义底部工具栏)
  - [5.4 技能 / 连接器 / 数据源选择器](#54-技能--连接器--数据源选择器)
- [6. 内联触发器（`/` 命令、`@` 提及）](#6-内联触发器-命令-提及)
- [7. 生命周期与钩子（总览）](#7-生命周期与钩子总览)
  - [7.1 时间线与组件对照](#71-时间线与组件对照)
  - [7.2 SessionPageView — 发送前](#72-sessionpageview--发送前)
  - [7.3 SessionPageView — prompt 轮次](#73-sessionpageview--prompt-轮次)
  - [7.4 SessionPageView — 会话创建 / bootstrap / 程序化发送](#74-sessionpageview--会话创建--bootstrap--程序化发送)
  - [7.5 SessionPageView — 认证 / 错误 / Events](#75-sessionpageview--认证--错误--events)
  - [7.6 PromptArea.View — UI 层钩子](#76-promptareaview--ui-层钩子)
- [8. 自定义欢迎页](#8-自定义欢迎页)
- [9. 独立使用 PromptArea](#9-独立使用-promptarea)

### API 参考

- [SessionPageView Props](#apiref-sessionpageview-props)
- [生命周期钩子速查表](#apiref-生命周期钩子速查表)
- [SessionPageView Events](#apiref-sessionpageview-events)
- [PromptArea.View Props](#apiref-promptareaview-props)
- [PromptArea.View Slots](#apiref-promptareaview-slots)
- [类型速查](#apiref-类型速查)
  - [ShortcutItem](#shortcutitem)
  - [TitleBarMenuItem](#titlebarmenuitem)
  - [AgentOption](#agentoption)
  - [ProviderOption](#provideroption)
  - [InlineTriggerSpec](#inlinetriggerspec)
  - [InlineTriggerContext](#inlinetriggercontext)
  - [InlinePopupSlotProps](#inlinepopupslotprops)
  - [PromptInputApi](#promptinputapi)
  - [InlineTriggerResult / InlineTriggerSubmitResult](#inlinetriggerresult--inlinetriggersubmitresult)
  - [InlinePaletteContext](#inlinepalettecontext)
- [导出清单](#apiref-导出清单)

### 附录

- [A. 环境要求](#a-环境要求)
- [B. 近期更新（2026-06）](#b-近期更新2026-06)
- [C. 常见问题](#c-常见问题)

---

# 使用指南

## 1. 安装与快速开始

### i. 简介

`agentrt-chat` 提供可嵌入的 **AgentRT 会话界面**，开箱包含：

- 消息列表与流式回复（含思考过程展示）
- 底部输入区（附件、快捷按钮、智能体/模型选择、发送/停止）
- 标题栏（会话标题、分享、重命名、删除菜单）
- SSE 与后端实时同步
- 内联触发器（`/` 命令面板、`@` 自定义提及）

两种接入方式：

| 方式 | 适用场景 |
|------|----------|
| **`SessionPageView`（推荐）** | 需要完整会话能力，传入 `directory` 即可 |
| **`PromptArea`** | 只要输入框，消息区与 API 由业务方自行实现 |

### ii. 安装

本包发布在**公司内部 npm 私服**。推荐用 [nrm](https://github.com/Pana/nrm) 管理源。

```bash
npm i agentrt-chat@0.5.2 --registry http://172.16.9.57:8081/repository/npm-group/
```

**peer 依赖**：`vue@^3.5`

### iii. 引入样式（必须）

```js
import 'agentrt-chat/dist/agentrt-chat.css'
```

### iv. 注册工作区 directory（必须）

```js
import { provideAgentrtSessionDirectory } from 'agentrt-chat'

provideAgentrtSessionDirectory(() => {
  const dir = getYourWorkspaceDirectory()
  return dir?.trim() || undefined
})
```

### v. 配置 API 代理

开发环境将 `/agentrt`（或你设置的 `apiBase`）代理到 AgentRT 服务：

```ts
// vite.config.ts
export default defineConfig({
  server: {
    proxy: {
      '/agentrt': {
        target: 'http://localhost:8080',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/agentrt/, '') || '/',
      },
    },
  },
})
```

---

## 2. 基本会话

已有真实 `sessionId` 时最简单的用法：

```vue
<script setup>
import { SessionPageView } from 'agentrt-chat'

const directory = '/path/to/agentrt-workspace'
const sessionId = 'ses_xxx'
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    api-base="/agentrt"
    bot-name="助手"
    placeholder="输入消息…"
  />
</template>
```

不传 `sessionId` 时组件展示内置的新会话欢迎页，用户发送首条消息后自动创建会话并跳转。

---

## 3. 嵌入场景（SPA / 工作台）

常见嵌入需求：首条消息前还没有真实 `sessionId`、需要注入 `system` 上下文、在外部触发发送。

### 3.1 占位会话 + 首轮自动建会话

场景：宿主先展示输入框，用户首次输入后才创建真实会话。

核心属性：

| 属性 | 说明 |
|------|------|
| `embedFirstTurnCreateSession` | 设为 `true`：用户首条消息前，组件自动创建会话 |
| `pendingSessionId` | 占位 ID，默认 `__mdt_pending__`（常量 `MDT_EMBED_PENDING_SESSION_ID`） |
| `onSessionCreated` | 创建成功回调，可写入业务库 / 路由 |

**推荐流程：**

1. `sessionId` 使用 `MDT_EMBED_PENDING_SESSION_ID`
2. 开启 `embed-first-turn-create-session`
3. 用户发送首条消息 → 自动建会话 → `onSessionCreated` → SSE 对话

```vue
<script setup>
import { SessionPageView, MDT_EMBED_PENDING_SESSION_ID } from 'agentrt-chat'

const directory = '/path/to/workspace'

function onSessionCreated(id) {
  // 将真实 sessionId 存入业务状态
}
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="MDT_EMBED_PENDING_SESSION_ID"
    embed-first-turn-create-session
    :on-session-created="onSessionCreated"
  />
</template>
```

### 3.2 外部带入首条消息（bootstrap）

从其他页面跳转进来时，自动发出第一条用户消息：

```vue
<SessionPageView
  :directory="directory"
  :session-id="MDT_EMBED_PENDING_SESSION_ID"
  embed-first-turn-create-session
  bootstrap-prompt-text="请分析以下检查结果..."
  @bootstrap-prompt-consumed="() => bootstrapText = ''"
/>
```

须配合占位会话 + `embedFirstTurnCreateSession`。提交后触发 `bootstrapPromptConsumed` 事件，宿主应清空 `bootstrapPromptText`。

### 3.3 注入 system 上下文

通过 `systemPrompt` 向每次 `prompt_async` 请求的 `system` 字段注入上下文：

```vue
<SessionPageView
  :directory="directory"
  :session-id="sessionId"
  :system-prompt="`患者ID: ${patientId}\n就诊科室: ${dept}`"
/>
```

### 3.4 REST 登录态（Winex Cookie 入站 / Demo 弹窗）

Agent 调用 Winex REST 时，后端在 **运行时内存**（按 sessionId）保存 Bearer + 租户，**不写入 session.data**。  
**Winex 同源 div 嵌入（推荐）**：Cookie 随 `fetch(credentials:'include')` 带到 AgentRT；`RestAuthIngressFilter` 在发消息 / 会话 API 时 sync 到 cache。

#### 模式开关

| 层级 | 配置 | 说明 |
|------|------|------|
| 前端 | `VITE_REST_AUTH_MODE=cookie` | Winex 生产：隐藏登录弹窗，所有 API `credentials: include` |
| 前端 | `VITE_REST_AUTH_MODE=demo`（默认） | 本地：Sidebar「开始登录」→ `POST /session/{id}/rest_auth` |
| 后端 | `agentrt.rest.auth.ingress.mode=both` | `cookie` / `header` / `both` / `off` |
| 后端 | `off` | 仅 demo 弹窗或显式 POST 注入 |

#### Winex 同源流程

1. Winex 登录 → `Set-Cookie`（建议 HttpOnly）
2. chatmsg 作为同页 div，请求 AgentRT 时 `credentials: 'include'`
3. `POST .../prompt_async` 等 → Filter 读 Cookie/`Authorization` → 写入运行时 cache
4. 异步 Agent 调 `rest_call` 时从 session 读 token（与 ThreadLocal 无关）
5. REST 401 且 refresh 失败 → session `logged_out`；下次带新 Cookie 的请求自动恢复

#### 后端 ingress 配置（`application-*.properties`）

```properties
agentrt.rest.auth.ingress.mode=both
agentrt.rest.auth.ingress.cookie-names=access_token,accessToken,token
agentrt.rest.auth.ingress.header-user-code=X-Winex-User-Code
agentrt.rest.auth.ingress.header-current-org-id=X-Winex-Current-Org-Id
# ...
```

#### 前端 cookie 模式（可选本地 Bearer 联调）

```env
VITE_REST_AUTH_MODE=cookie
# 生产由 Winex Cookie 提供；本地无 Cookie 时可临时设：
# VITE_REST_AUTH_BEARER=eyJ...
```

#### Embed：`restAuthBootstrap`（iframe / 宿主直传 token 备选）

仍支持 props 注入；**cookie 模式下**组件只读 `GET /session/{id}/rest_auth` 展示状态，不再主动 POST。

| 属性 | 说明 |
|------|------|
| `restAuthBootstrap` | demo / iframe 备选：`bearerToken` 或凭据 |
| `onRestAuthRequired` | session `logged_out` 时回调宿主刷新 |

```vue
<script setup>
import { ref } from 'vue'
import { SessionPageView, type RestAuthBootstrap } from 'agentrt-chat'

const directory = '/path/to/workspace'
const sessionId = ref('ses_xxx')

const restAuthBootstrap = ref<RestAuthBootstrap>({
  bearerToken: '从宿主 SSO 读取',
  userCode: 'demo',
  loginUrl: 'http://gateway',
  currentOrgId: '...',
  hospitalSoid: '...',
  expiresIn: 3600,
})

async function onRestAuthRequired(info) {
  // 刷新 token 后更新 bootstrap，组件 watch 会重新注入
  restAuthBootstrap.value = {
    ...restAuthBootstrap.value,
    bearerToken: await refreshTokenFromHost(),
  }
}
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    api-base="/agentrt"
    :rest-auth-bootstrap="() => restAuthBootstrap"
    :on-rest-auth-required="onRestAuthRequired"
  />
</template>
```

**公共 API（宿主也可手动注入）：**

```ts
import {
  postRestAuthInject,
  injectRestAuthForSession,
  injectRestAuthToAllSessions,
  type RestAuthBootstrap,
} from 'agentrt-chat'

await injectRestAuthForSession(sessionId, directory, {
  bearerToken: token,
  loginUrl: gatewayBase,
  currentOrgId,
})
```

**demo 联调：** Sidebar「开始登录」模拟 Winex 已登录；凭据缓存在 `sessionStorage`（`agentrt:demoRestAuth`），刷新后对当前 session 懒补注入。生产嵌入应使用 `bearerToken`，勿硬编码密码。

### 3.5 外部程序化发送

当需要在组件外部触发与"用户点击发送"相同的效果时，使用 `onPromptSubmitReady`：

```ts
// 回调签名
onPromptSubmitReady?: (api: {
  submitText: (text: string) => void | Promise<void>
  getSessionId: () => string | undefined
}) => void | (() => void)
```

```vue
<script setup>
let externalSubmit: ((text: string) => void) | null = null

function onPromptSubmitReady(api) {
  externalSubmit = api.submitText
  return () => { externalSubmit = null } // 组件卸载时清理
}
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    :on-prompt-submit-ready="onPromptSubmitReady"
  />
</template>
```

> **不要**在业务里直连 `prompt_async`。等 `SessionPageView` 挂载后用 `submitText` 发送，才能正确获得思考态、SSE 流和乐观更新。

---

## 4. 自定义标题栏菜单

标题栏包含会话标题（双击可编辑）、返回上级按钮（有父会话时），以及右侧"更多选项"下拉菜单。

**默认菜单项**（从上到下）：

| 菜单项 | 说明 | 触发条件 |
|--------|------|----------|
| 新增查询 | 将当前会话保存为查询 | 须有 SaveQueryDialog 注入 |
| 会话分享 | 生成分享链接 | 自动可用 |
| 重命名 | 等价于双击标题 | 自动可用 |
| 删除 | 弹出确认后删除会话 | 自动可用 |

**追加自定义菜单项**：注入 `titleBarMenuItems`，追加在"重命名"与"删除"之间。

```ts
import type { TitleBarMenuItem } from 'agentrt-chat'
// { label: string; handler: () => void }
```

```vue
<script setup>
import { SessionPageView } from 'agentrt-chat'
import type { TitleBarMenuItem } from 'agentrt-chat'

const titleBarMenuItems: TitleBarMenuItem[] = [
  { label: '导出报告', handler: () => { /* 触发报告导出 */ } },
]
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    :title-bar-menu-items="titleBarMenuItems"
  />
</template>
```

---

## 5. 自定义底部工具栏

底部输入区由上下两部分组成：文本输入框 + 工具栏。工具栏从左到右为：

1. **智能体选择器**
2. **模型选择器**
3. **技能 / 连接器 / 数据源选择器**（可选，默认隐藏，见 [5.4](#54-技能--连接器--数据源选择器)）
4. **快捷按钮区**（`shortcuts` + `promptExtra`）
5. **回形针（附件）+ 麦克风（语音）+ 发送/停止**（固定内置）

### 5.1 快捷按钮（shortcuts）

若 `shortcut.prompt` 非空，点击后自动提交该文案：

```ts
interface ShortcutItem {
  label: string         // 按钮展示文本
  action?: string       // 供宿主埋点；不传 prompt 时仅触发 shortcutClick 事件
  prompt?: string       // 非空时点击直接提交该文案
}
```

```vue
<script setup>
import { SessionPageView } from 'agentrt-chat'
import type { ShortcutItem } from 'agentrt-chat'

const shortcuts: ShortcutItem[] = [
  { label: '生成文书', prompt: '根据当前患者信息生成入院文书' },
  { label: '辅助诊断', prompt: '请根据检查结果给出鉴别诊断' },
  { label: '用药建议', action: 'drug_advice' },
]
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    :shortcuts="shortcuts"
    @shortcut-click="(s) => console.log('点击:', s.label)"
  />
</template>
```

### 5.2 扩展组件（promptExtra）

在快捷按钮旁渲染自定义 Vue 组件（如"清空上下文"按钮）。附件和语音已由组件内置，无需通过此属性添加。

```vue
<script setup>
import ExtraToolbar from './ExtraToolbar.vue'
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    :prompt-extra="ExtraToolbar"
  />
</template>
```

### 5.3 智能体与模型选择器（agents / providers）

不传时自动从 `/agent`、`/provider` 拉取；传入值（含空数组）则完全替代自动拉取：

```ts
interface AgentOption {
  name: string
  display_name?: string
  description?: string
  hidden?: boolean          // true 则不显示在下拉列表
}

interface ProviderOption {
  id: string
  name?: string
  models?: Record<string, { id?: string; name?: string }>
}
```

```vue
<SessionPageView
  :directory="directory"
  :agents="[
    { name: 'default', display_name: '通用助手' },
    { name: 'coder', display_name: '代码助手' },
  ]"
  :providers="[
    { id: 'deepseek', name: 'DeepSeek', models: { 'deepseek-v4': { name: 'DeepSeek V4' } } },
  ]"
/>
```

### 5.4 技能 / 连接器 / 数据源选择器

底部输入栏在智能体、模型选择器之后，可额外展示三个与 AgentRT 后端联动的选择器：

| 选择器 | 属性 | 说明 |
|--------|------|------|
| 技能 | `showSkillPicker` | 按当前智能体加载 Agent Skills，选中后插入输入框 chip |
| 连接器 | `showConnectorPicker` | 管理 MCP / REST 等连接器绑定 |
| 数据源 | `showDatasourcePicker` | 切换会话数据源（`PATCH /session/:id/datasource`） |

**默认均为 `false`（隐藏）**，嵌入宿主通常不需要展示；本仓库 demo 与完整 chatmsg 前台会显式开启。

```vue
<SessionPageView
  :directory="directory"
  :session-id="sessionId"
  show-skill-picker
  show-connector-picker
  show-datasource-picker
/>
```

独立使用 `PromptArea.View` 时传同名 props 即可；数据源切换若需写入会话系统提示，配合 `pickerSessionId` 与 `onDatasourceSwitchNotice`。

---

## 6. 内联触发器（`/` 命令、`@` 提及）

在输入框中以特定前缀开头时，自动弹出命令面板或自定义浮层。

### 6.1 四种模式

| 模式 | `onTrigger` 返回值 | 行为 |
|------|-------------------|------|
| **命令面板** | （不经过 `onTrigger`） | 前缀未写完整时弹出面板，键盘导航后自动补全 |
| **弹窗选择** | `void` | 打开 `inlinePopupSlot` 自定义浮层 |
| **文本替换** | `string` | 将触发区间替换为指定文本 |
| **直接提交** | `{ submitPrompt }` | 清空输入框并直接提交 |

### 6.2 声明触发器

```ts
import type { InlineTriggerSpec } from 'agentrt-chat'

const inlineTriggers: InlineTriggerSpec[] = [
  // 弹窗选择：@: 提及患者
  {
    prefix: '@:',
    id: 'patient-mention',
    label: '@ 患者提及',
    description: '选择就诊患者并插入标签',
    interceptEnter: true,
    onTrigger() { /* void → 打开 inlinePopupSlot */ },
  },
  // 直接提交：/ppt 生成 PPT
  {
    prefix: '/ppt',
    id: 'cmd-ppt',
    label: '/ppt 生成PPT',
    description: '根据当前对话生成演示文稿',
    onTrigger() {
      return { submitPrompt: '请根据以上对话内容生成一份PPT大纲' }
    },
  },
  // 文本替换：/date → 当前日期
  {
    prefix: '/date',
    id: 'cmd-date',
    label: '/date 插入日期',
    description: '替换为当前日期',
    onTrigger() {
      return new Date().toLocaleDateString()
    },
  },
]
```

### 6.3 键盘导航

| 按键 | 行为 |
|------|------|
| `↑` / `↓` | 上下导航候选命令 |
| `Enter` / `Tab` | 选中当前高亮命令 |
| `Esc` | 关闭命令面板 |

### 6.4 编写浮层组件

浮层通过 props 接收 `active`、`inputApi`、`triggerContext` 等（类型 `InlinePopupSlotProps`，详见 [API 参考](#inlinepopupslotprops)）。

**必做：**
- 根节点加 `data-chatmsg-inline-ui`，否则点击面板会被当做"点外面"而关闭
- 选中后用 `inputApi.replaceRangeWithHtml(start, end, html)` 插入内容，再调用 `dismissInlineTrigger()`
- `start` 取 `triggerContext.triggerRange.start`，`end` 取 `inputApi.getCaretOffset()`

插入 `contenteditable="false"` 标签时，库会自动添加 `data-chatmsg-mention-chip` 标记，支持整颗删除。

### 6.5 完整示例

```vue
<script setup>
import { SessionPageView } from 'agentrt-chat'
import type { InlineTriggerSpec } from 'agentrt-chat'
import PatientMentionPopup from './PatientMentionPopup.vue'

const directory = '/path/to/workspace'

const inlineTriggers: InlineTriggerSpec[] = [
  {
    prefix: '@:',
    id: 'patient-mention',
    label: '@ 患者提及',
    interceptEnter: true,
    onTrigger() {},
  },
  {
    prefix: '/ppt',
    id: 'cmd-ppt',
    label: '生成 PPT',
    onTrigger() {
      return { submitPrompt: '请根据以上对话内容生成一份PPT大纲' }
    },
  },
]
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    :inline-triggers="inlineTriggers"
    :inline-popup-slot="PatientMentionPopup"
  />
</template>
```

---

## 7. 生命周期与钩子（总览）

宿主接入时最容易混淆的是：**同一语义在不同组件层有不同名字**。本章把所有钩子集中说明，并标明所属组件。

> **选型建议**
>
> - 嵌入完整会话页 → 只用 **`SessionPageView` props / events**
> - 只复用输入框 → 用 **`PromptArea.View` props**，发消息 / SSE / 流式结束需**自行实现**
> - `PromptArea.onSubmit` **不是** `SessionPageView.onPromptStart`：前者是「用户点了发送按钮」，后者是「后端 `prompt.start` / Agent 开始推理」

### 7.1 时间线与组件对照

一轮用户提问从点击发送到 Agent 结束，典型顺序如下（`SessionPageView` 内部路径）：

```
用户点击发送 / Enter
  → [PromptArea] onSubmit（UI 事件，无 sessionId）
  → serializePromptForSubmit → transformBeforeSubmit → preparePromptSubmit
  → POST prompt_async（乐观 busy）
  → SSE session.status busy
  → SSE prompt.start（或 session.status busy）
  → onPromptStart({ sessionId })          ← 宿主：Agent 已接管 prompt
  → … 流式吐字 / 工具调用 …
  → SSE session.status idle + prompt.complete（库内合并去重）
  → onPromptStop({ sessionId })           ← 宿主：一轮结束
```

用户点击「停止」时：

```
[PromptArea] onAbort（UI 事件）
  → onSessionAbort({ sessionId })         ← 宿主：同步阻断 auto-flow（abort HTTP 之前）
  → POST abort
  → … 随后仍会 onPromptStop 一次 …
```

#### 组件对照表

| 阶段 | SessionPageView（宿主 props / events） | PromptArea.View（独立输入区） | 说明 |
|------|----------------------------------------|-------------------------------|------|
| 发送前序列化 / 改写 | `serializePromptForSubmit`、`transformBeforeSubmit` | —（自行读 DOM） | 仅 SessionPageView |
| 发送前拦截 | `preparePromptSubmit` | — | 返回 `false` 取消发送 |
| 用户点击发送 | —（内部接 PromptArea） | `onSubmit` | **UI 事件**，无 `sessionId` |
| 用户点击停止 | `onSessionAbort` | `onAbort` | SessionPageView 带 `sessionId` |
| 跳过停止 API | `skipPromptAbort` | — | — |
| Agent 开始推理 | `onPromptStart` | — | SSE `prompt.start` 或 `session.status → busy` |
| 一轮 prompt 结束 | `onPromptStop` | — | 替代旧版 `onSessionIdle` |
| 会话首次创建 | `onSessionCreated` | — | 首条消息建会话后 |
| 外部首条文案 | `bootstrapPromptText` + `@bootstrap-prompt-consumed` | — | — |
| 程序化发送 | `onPromptSubmitReady` | — | 暴露 `submitText` |
| REST 登录失效 | `onRestAuthRequired` | — | — |
| 全局错误 | `onError` | — | 含 `prompt_error` |
| 发送/停止按钮态 | —（内部 `sending` + SSE busy） | `sending` prop | 由宿主传入 |
| 权限弹窗决策 | — | `request`、`responding`、`onDecide` | 工具权限 |
| 内联 `/` 直接提交 | —（SessionPageView 内建） | `onInlineSubmitPrompt` | — |
| 数据源切换提示 | — | `onDatasourceSwitchNotice` | — |
| 快捷按钮 | `@shortcut-click` | — | Event |

#### 类型

```ts
import type { PromptLifecycleInfo } from 'agentrt-chat'

interface PromptLifecycleInfo {
  sessionId: string
}
```

---

### 7.2 SessionPageView — 发送前

在用户点击发送之后、HTTP 发出之前执行，**不会**收到 `onPromptStart`（那时 Agent 尚未吐字）。

| 属性 | 类型 | 说明 |
|------|------|------|
| `serializePromptForSubmit` | `(el: HTMLDivElement) => string` | DOM → 纯文本（如 chip → `@patient:123`） |
| `transformBeforeSubmit` | `(text: string) => string \| Promise<string>` | 改写正文 |
| `preparePromptSubmit` | `(text: string) => Promise<boolean \| void>` | 异步前置；**`false` 取消发送** |
| `skipPromptAbort` | `() => boolean` | 返回 `true` 时不调 abort API |

**执行顺序：**

1. `serializePromptForSubmit`
2. `transformBeforeSubmit`
3. `preparePromptSubmit`
4. 发起 `prompt_async`（含乐观更新）

典型场景：`preparePromptSubmit` 里先路由跳转并 `return false`；到目标页后用 `onPromptSubmitReady` 的 `submitText` 补发。

---

### 7.3 SessionPageView — prompt 轮次

宿主感知 **Agent 一轮执行** 的核心回调（MDT 右侧面板刷新、auto-flow 编排等）。

#### `onPromptStart` — Agent 开始推理

- **触发时机**：当前轮内，SSE 收到后端 **`prompt.start`**（Agent 接管 prompt）；若未收到则用 **`session.status → busy`** 兜底
- **不是**：用户点击发送、或首条 text 流式输出（比吐字更早）
- **频率**：每轮最多 **1 次**；`onPromptStop` 后下一轮 busy 重置

```vue
<SessionPageView
  :directory="directory"
  :session-id="sessionId"
  :on-prompt-start="({ sessionId }) => showStreamingIndicator(sessionId)"
/>
```

#### `onPromptStop` — 一轮 prompt 结束

- **触发时机**：SSE 合并信号 `session.status → idle`、`prompt.complete`、`prompt_error` 经**去重**后，每轮通知宿主 **1 次**
- **替代**：旧版 `onSessionIdle`（已移除；旧版因同一 flush 内多路 idle 信号会连调 3 次）
- **内部**：`useSessionSSE` 在 idle 时注入 `promptSubmitHandler.onSessionIdle()` 重置 sending；todo / dock 等副作用走同一 `onPromptStop` 通道，其中 `reason: 'rehydrate'`（SSE 重连）**不会**转发给宿主 prop
- **不触发**：SSE 重连 rehydrate 时宿主 `onPromptStop` prop（仅内部 sending 重置 + todo 同步）

适用：刷新右侧洞察、auto-flow 在 agent 一轮结束后推进、同步业务库状态。

```vue
<SessionPageView
  :directory="directory"
  :session-id="sessionId"
  :on-prompt-stop="({ sessionId }) => refreshSidePanel(sessionId)"
/>
```

#### `onSessionAbort` — 用户停止生成

- **触发时机**：用户点击输入区「停止」时，在 abort HTTP **之前** **同步**触发
- **用途**：立即阻断宿主侧 auto-flow 续发，避免 stop 后仍发下一条 prompt

```vue
<script setup>
function onSessionAbort({ sessionId }) {
  orchestrator.onUserAbortSession(sessionId)
}
</script>

<template>
  <SessionPageView
    :directory="directory"
    :session-id="sessionId"
    :on-session-abort="onSessionAbort"
  />
</template>
```

#### 组合示例（MDT 工作台）

```vue
<SessionPageView
  :directory="directory"
  :session-id="sessionId"
  :on-prompt-start="onPromptStart"
  :on-prompt-stop="onPromptStop"
  :on-session-abort="onSessionAbort"
/>
```

---

### 7.4 SessionPageView — 会话创建 / bootstrap / 程序化发送

| 属性 / 事件 | 触发时机 |
|-------------|----------|
| `onSessionCreated(sessionId)` | 会话 id 首次落库（含 `embedFirstTurnCreateSession` 首轮创建） |
| `bootstrapPromptText` + `bootstrapPromptFiles` | 挂载后自动提交首条（须占位会话 + `embedFirstTurnCreateSession`） |
| `@bootstrap-prompt-consumed` | 上述首条已提交，宿主应清空 bootstrap 状态 |
| `onPromptSubmitReady(api)` | 挂载后暴露 `{ submitText, getSessionId }`；卸载时若返回函数则调用 |

```ts
onPromptSubmitReady?: (api: {
  submitText: (text: string) => void | Promise<void>
  getSessionId: () => string | undefined
}) => void | (() => void)
```

> 不要直连 `prompt_async`。须通过 `submitText` 才能正确获得乐观更新、思考态与 SSE 流。

---

### 7.5 SessionPageView — 认证 / 错误 / Events

| 属性 / 事件 | 说明 |
|-------------|------|
| `onRestAuthRequired` | session REST 登录失效且无法自动注入时 |
| `onError` | 全局错误（含 SSE `prompt_error` 触发的 toast） |
| `@shortcut-click` | 快捷按钮点击（内联命令直接提交时也会触发） |

**连接参数（非生命周期，但常与此章一起配置）：**

| 属性 | 说明 |
|------|------|
| `userId` | 写入 `X-Agentrt-User-Id`，用于数字分身等；未传时读 `VITE_AGENTRT_USER_ID` |

---

### 7.6 PromptArea.View — UI 层钩子

独立使用 `PromptArea.View` 时，**没有** `onPromptStart` / `onPromptStop`：消息区与 SSE 由业务方负责，须自行在 SSE 里实现类似语义。

| 属性 | 类型 | 说明 |
|------|------|------|
| `onSubmit` | `() => void` | 用户点发送或 Enter；**无参数**，须通过 `inputRef` 读 `innerText` |
| `onAbort` | `() => void` | 用户点停止（须 `sending === true`） |
| `sending` | `boolean` | 是否显示为停止钮；由**宿主**根据自家 busy 态传入 |
| `responding` | `boolean` | 权限弹窗决策中，禁用按钮 |
| `onDecide` | `("once" \| "always" \| "reject") => void` | 权限请求结果 |
| `onInlineSubmitPrompt` | `(payload) => void` | 内联触发器返回 `{ submitPrompt }` 时 |
| `onDatasourceSwitchNotice` | `(notice: string) => void` | 切换数据源后的系统提示 |
| `onAddPromptFiles` / `onRemovePromptFile` | — | 附件增删 |
| `onPickerSelectAgent` / `onPickerSelectModel` | — | 选择器变更 |
| `onReasoningDisplayChange` | `(mode) => void` | 推理展示 layout 切换 |

`SessionPageView` 内部将 `SessionMainColumn` 的 `submitPrompt` / `abortSession` 接到上述 UI 事件，再经 `PageHandlers` → `PromptSubmitHandler` → SSE，最终才触发 §7.3 的宿主回调。

---

## 8. 自定义欢迎页

不传 `sessionId` 时默认展示内置欢迎页。可通过以下属性完全替换：

| 属性 | 说明 |
|------|------|
| `newSessionView` | 完全替换欢迎页的 Vue 组件 |
| `welcomeSubmit` | 接管首条消息提交逻辑。不传时走内置流程（创建会话 → 发起 prompt → 跳转） |

```vue
<script setup>
import { SessionPageView } from 'agentrt-chat'
import CustomWelcome from './CustomWelcome.vue'

async function handleWelcomeSubmit(text) {
  const sessionId = await createSession(text)
  // ... 跳转或更新状态
}
</script>

<template>
  <SessionPageView
    :directory="directory"
    :new-session-view="CustomWelcome"
    :welcome-submit="handleWelcomeSubmit"
  />
</template>
```

---

## 9. 独立使用 PromptArea

只复用底部输入框；消息列表、SSE、发消息 API 需自行实现。**生命周期钩子见 [第 7.6 节](#76-promptareaview--ui-层钩子)**，不要与 `SessionPageView` 的 `onPromptStart` / `onPromptStop` 混用。

```js
import { PromptArea } from 'agentrt-chat'
// 模板：<PromptArea.View ... />
```

最小示例：

```vue
<script setup>
import { PromptArea } from 'agentrt-chat'

const language = { t: (key) => key }
let inputEl = null

function setInputRef(el) { inputEl = el }

function onSubmit() {
  const text = (inputEl?.innerText ?? '').trim()
  if (!text) return
  inputEl.textContent = ''
  // 在此调用你的发消息接口
}
</script>

<template>
  <PromptArea.View
    :centered="true"
    embedded
    :language="language"
    :prompt-ready="true"
    prompt-fallback="加载中…"
    :input-ref="setInputRef"
    new-session-worktree="main"
    :on-new-session-worktree-reset="() => {}"
    :request="undefined"
    :responding="false"
    :on-decide="() => {}"
    :on-submit="onSubmit"
    placeholder-override="输入消息…"
  >
    <template #footer>
      <button @click="handleExtra">自定义按钮</button>
    </template>
  </PromptArea.View>
</template>
```

`onSubmit` 没有参数，需通过 `input-ref` 自行读取 `innerText`。

按需扩展能力（UI 层，非 SessionPageView 宿主生命周期）：

| 需求 | 相关属性 |
|------|----------|
| 停止生成 | `sending`、`onAbort` |
| 附件 | `pendingPromptFiles`、`onAddPromptFiles`、`onRemovePromptFile` |
| 智能体 / 模型 | `pickerWorkspaceDirectory`、`pickerSelected*` |
| 技能 / 连接器 / 数据源 | `showSkillPicker`、`showConnectorPicker`、`showDatasourcePicker` |
| 内联触发器 | `inlineTriggers`、`inlinePopupSlot`、`onInlineSubmitPrompt` |
| 权限请求 | `request`、`responding`、`onDecide` |
| 快捷按钮 | `#footer` slot |

---

# API 参考

以下表格供速查，教程和示例请见上方 [使用指南](#使用指南)。

## APIref: SessionPageView Props

### 基础连接

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `directory` | `string` | — | **必填**，工作区目录 |
| `apiBase` | `string` | `"/agentrt"` | HTTP API 前缀 |
| `sessionId` | `string \| undefined` | — | 会话 ID；不传显示欢迎/新会话态 |
| `userId` | `string \| undefined` | 环境变量 | 当前用户 ID（写入 `X-Agentrt-User-Id`） |
| `defaultAgent` | `string \| undefined` | 后端默认 | 默认智能体名称 |
| `defaultModel` | `{ providerID: string; modelID: string } \| undefined` | 后端默认 | 默认模型 |
| `navigate` | `(path: string) => void` | `location.href` | 页内跳转 |
| `getSessionBase` | `() => string` | `() => ""` | 自定义 API 基路径 |
| `i18nDict` | `Record<string, string>` | — | 追加文案翻译 |
| `restAuthBootstrap` | `RestAuthBootstrap \| () => ...` | — | 宿主 REST 登录上下文，session 切换/创建时自动注入 |
| `onRestAuthRequired` | `(info: RestAuthRequiredInfo) => void` | — | session 未登录且无法自动注入时回调 |

### 界面展示

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `showTitleBar` | `boolean` | `true` | 会话标题栏 |
| `showContentArea` | `boolean` | `true` | 消息区 |
| `showPromptBar` | `boolean` | `true` | 底部输入区 |
| `contentBg` | `string` | — | 消息区背景色（支持 `transparent`） |
| `botName` | `string` | — | 助手名称 |
| `botAvatar` | `string` | — | 助手头像 URL |
| `userName` | `string` | — | 用户名称 |
| `userAvatar` | `string` | — | 用户头像 URL |
| `placeholder` | `string` | — | 输入框占位符 |
| `showTurnActions` | `boolean` | `false` | 每轮消息底部操作按钮 |
| `showDiffs` | `boolean` | `false` | 文件变更折叠面板 |
| `reasoningDisplay` | `"viewport" \| "inline"` | `"viewport"` | 推理过程展示方式：`viewport` 收入可折叠的「推理过程」面板，最终回复独立展示；`inline` 在时间线内平铺过程步骤（无折叠面板） |

### 标题栏

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `titleBarMenuItems` | `TitleBarMenuItem[]` | — | 标题栏菜单追加项（在重命名与删除之间） |

### 底部工具栏

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `shortcuts` | `ShortcutItem[]` | — | 快捷按钮列表 |
| `promptExtra` | `Component` | — | 发送按钮左侧扩展组件 |
| `agents` | `AgentOption[]` | `undefined` | 可选智能体列表；`undefined` 时自动拉取 |
| `providers` | `ProviderOption[]` | `undefined` | 可选模型列表；`undefined` 时自动拉取 |
| `showSkillPicker` | `boolean` | `false` | 底部「技能」选择器 |
| `showConnectorPicker` | `boolean` | `false` | 底部「连接器」选择器 |
| `showDatasourcePicker` | `boolean` | `false` | 底部「数据源」选择器 |

### 内联命令

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `inlineTriggers` | `InlineTriggerSpec[]` | — | 内联触发器列表（`/`、`@` 等） |
| `inlinePopupSlot` | `Component` | — | 内联弹窗挂载组件 |

### 欢迎页

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `newSessionView` | `Component` | — | 替换欢迎页的 Vue 组件 |
| `welcomeSubmit` | `(text: string) => void \| Promise<void>` | — | 欢迎页首条消息提交逻辑 |

### 嵌入

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `embedFirstTurnCreateSession` | `boolean` | `false` | 首条消息前自动创建会话 |
| `pendingSessionId` | `string` | `"__mdt_pending__"` | 占位会话 ID |
| `bootstrapPromptText` | `string` | — | 自动提交的首条文案 |
| `bootstrapPromptFiles` | `File[]` | — | 配套附件 |
| `systemPrompt` | `string` | — | 注入 `prompt_async` 的 `system` 字段 |

### 钩子（发送前 + 生命周期）

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `serializePromptForSubmit` | `(el: HTMLDivElement) => string` | — | 发送前：DOM 序列化 |
| `transformBeforeSubmit` | `(text: string) => string \| Promise<string>` | — | 发送前：改写正文 |
| `preparePromptSubmit` | `(text: string) => Promise<boolean \| void>` | — | 发送前：拦截；`false` 取消 |
| `skipPromptAbort` | `() => boolean` | — | `true` 时跳过 abort API |
| `onPromptStart` | `(info: PromptLifecycleInfo) => void` | — | Agent 开始推理（`prompt.start` / busy） |
| `onPromptStop` | `(info: PromptLifecycleInfo) => void` | — | 一轮 prompt 结束（idle 信号去重后） |
| `onSessionAbort` | `(info: PromptLifecycleInfo) => void` | — | 用户点停止；**abort HTTP 之前**同步触发 |
| `onSessionCreated` | `(id: string) => void` | — | 会话首次创建成功 |
| `onPromptSubmitReady` | 见 [§7.4](#74-sessionpageview--会话创建--bootstrap--程序化发送) | — | 程序化 `submitText` |
| `onRestAuthRequired` | `(info: RestAuthRequiredInfo) => void` | — | REST 登录需宿主刷新 |
| `onError` | `(msg: string) => void` | — | 全局错误 |

## APIref: 生命周期钩子速查表

按组件分列，便于与 [第 7 章](#7-生命周期与钩子总览) 对照。

### SessionPageView — props

| 钩子 | 阶段 | 参数 |
|------|------|------|
| `serializePromptForSubmit` | 发送前 | `HTMLDivElement` |
| `transformBeforeSubmit` | 发送前 | `rawText: string` |
| `preparePromptSubmit` | 发送前 | `text: string` → `false` 取消 |
| `skipPromptAbort` | 停止 | `() => boolean` |
| `onPromptStart` | 推理开始 | `{ sessionId }` |
| `onPromptStop` | 一轮结束 | `{ sessionId }` |
| `onSessionAbort` | 用户停止 | `{ sessionId }` |
| `onSessionCreated` | 建会话 | `sessionId: string` |
| `onPromptSubmitReady` | 挂载 | `{ submitText, getSessionId }` |
| `onRestAuthRequired` | 认证 | `RestAuthRequiredInfo` |
| `onError` | 错误 | `error: string` |

### SessionPageView — events

| 事件 | 阶段 | 参数 |
|------|------|------|
| `shortcutClick` | 快捷操作 | `ShortcutItem` |
| `bootstrapPromptConsumed` | bootstrap 已提交 | — |

### PromptArea.View — props（UI 层）

| 钩子 | 阶段 | 参数 |
|------|------|------|
| `onSubmit` | 用户点发送 | —（读 `inputRef`） |
| `onAbort` | 用户点停止 | — |
| `onDecide` | 权限弹窗 | `"once" \| "always" \| "reject"` |
| `onInlineSubmitPrompt` | 内联直接提交 | `InlineTriggerSubmitResult` |
| `onDatasourceSwitchNotice` | 切换数据源 | `notice: string` |
| `onAddPromptFiles` / `onRemovePromptFile` | 附件 | `FileList` / `id` |
| `onPickerSelectAgent` / `onPickerSelectModel` | 选择器 | 见类型定义 |
| `onReasoningDisplayChange` | 推理 layout | `ReasoningDisplay` |

> `PromptArea` 的 `sending`、`responding` 为**状态 props**，不是回调。

## APIref: SessionPageView Events

| 事件 | 参数 | 说明 |
|------|------|------|
| `shortcutClick` | `ShortcutItem` | 快捷按钮被点击（内联命令直接提交时也会触发） |
| `bootstrapPromptConsumed` | — | 首条文案已提交，宿主应清空 `bootstrapPromptText` |

## APIref: PromptArea.View Props

> 生命周期语义见 [§7.6 PromptArea.View — UI 层钩子](#76-promptareaview--ui-层钩子)。下表为完整 props 速查。

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `centered` | `boolean` | — | 是否居中 |
| `embedded` | `boolean` | — | 嵌入模式（去外层留白） |
| `inputClass` | `string` | — | 传给 `PromptInput` 的根 class |
| `flushHorizontal` | `boolean` | — | 完全去掉横向 padding |
| `placeholderOverride` | `string` | — | 覆盖占位文案 |
| `modelSelectorHideSearchBar` | `boolean` | — | 隐藏模型选择器搜索栏 |
| `sending` | `boolean` | — | 发送中（按钮变停止态） |
| `onAbort` | `() => void` | — | 停止回调 |
| `onSubmit` | `() => void` | — | 发送回调（无参数，需读 `inputRef`） |
| `inputRef` | `(el: HTMLDivElement) => void` | — | 输入框引用 |
| `promptReady` | `boolean` | — | 输入区就绪 |
| `promptFallback` | `string` | — | 未就绪时的兜底文案 |
| `newSessionWorktree` | `string` | — | 新会话 worktree |
| `onNewSessionWorktreeReset` | `() => void` | — | 重置 worktree |
| `request` | `PermissionRequest \| undefined` | — | 权限请求数据 |
| `responding` | `boolean` | — | 正在响应权限 |
| `onDecide` | `("once" \| "always" \| "reject") => void` | — | 权限决定 |
| `language` | `{ t: (k: string) => string }` | — | i18n 对象 |
| `resolveQueryFileContent` | `(path, dir) => Promise<string \| null>` | — | 查询文件内容解析 |
| `queryListProvider` | `() => Promise<Array<...>>` | — | 查询列表提供者 |
| `pickerWorkspaceDirectory` | `() => string` | — | 工作区目录 |
| `pickerAgentsOverride` | `() => AgentOption[] \| undefined` | — | 智能体列表 |
| `pickerProvidersOverride` | `() => ProviderOption[] \| undefined` | — | 模型列表 |
| `pickerSelectedAgentName` | `string` | — | 当前智能体 |
| `pickerSelectedProviderId` | `string` | — | 当前 provider |
| `pickerSelectedModelId` | `string` | — | 当前模型 |
| `onPickerSelectAgent` | `(name: string) => void` | — | 选择智能体 |
| `onPickerSelectModel` | `(providerId, modelId) => void` | — | 选择模型 |
| `pickerAgentsEmptyText` | `string` | — | 智能体为空文案 |
| `pickerModelsEmptyText` | `string` | — | 模型为空文案 |
| `pendingPromptFiles` | `PendingPromptFileItem[]` | — | 待发送附件 |
| `onAddPromptFiles` | `(files: FileList \| File[]) => void` | — | 添加附件 |
| `onRemovePromptFile` | `(id: string) => void` | — | 移除附件 |
| `fileUploadAccept` | `string` | — | 文件类型限制 |
| `inlineTriggers` | `InlineTriggerSpec[]` | — | 内联触发器 |
| `inlinePopupSlot` | `Component` | — | 内联弹窗组件 |
| `onInlineSubmitPrompt` | `(payload: InlineTriggerSubmitResult) => void` | — | 内联直接提交回调 |
| `showSkillPicker` | `boolean` | `false` | 底部「技能」选择器 |
| `showConnectorPicker` | `boolean` | `false` | 底部「连接器」选择器 |
| `showDatasourcePicker` | `boolean` | `false` | 底部「数据源」选择器 |
| `pickerSessionId` | `() => string \| undefined` | — | 当前会话 ID（数据源切换等） |
| `onDatasourceSwitchNotice` | `(notice: string) => void` | — | 切换数据源后插入系统提示 |

## APIref: PromptArea.View Slots

| Slot 名 | 说明 |
|---------|------|
| `#footer` | 渲染在智能体/模型选择器之后、右侧固定按钮之前的工具栏区域 |

## APIref: 类型速查

### PromptLifecycleInfo

```ts
interface PromptLifecycleInfo {
  sessionId: string
}
```

用于 `onPromptStart`、`onPromptStop`、`onSessionAbort`。

```ts
interface ShortcutItem {
  label: string           // 按钮展示文本
  action?: string         // 宿主演绎/埋点
  prompt?: string         // 非空时点击直接提交
}
```

### TitleBarMenuItem

```ts
interface TitleBarMenuItem {
  label: string
  handler: () => void
}
```

### AgentOption

```ts
interface AgentOption {
  name: string
  display_name?: string
  description?: string
  mode?: string
  hidden?: boolean
}
```

### ProviderOption

```ts
interface ProviderOption {
  id: string
  name?: string
  models?: Record<string, { id?: string; name?: string }>
}
```

### InlineTriggerSpec

```ts
interface InlineTriggerSpec {
  prefix: string                                              // 触发前缀，如 "/" 或 "@:"
  id: string                                                  // 触发器 ID
  label?: string                                              // 命令面板展示名
  description?: string                                        // 副文案
  interceptEnter?: boolean                                    // 阻止 Enter 直接发送
  onTrigger: (ctx: InlineTriggerContext) => InlineTriggerResult
}
```

### InlineTriggerContext

```ts
interface InlineTriggerContext {
  triggerId: string
  prefix: string
  query: string                       // 前缀后的已输入片段
  fullText: string                    // 输入框全文
  triggerRange: { start: number; end: number }
  caretOffset: number
  inputApi: PromptInputApi
}
```

### InlinePopupSlotProps

```ts
interface InlinePopupSlotProps {
  active: boolean
  triggerId: string | null
  inputEl: HTMLDivElement | null
  inputApi: PromptInputApi
  triggerContext: InlineTriggerContext | null
  paletteContext: InlinePaletteContext | null
  paletteActiveIndex: number
}
```

### PromptInputApi

| 方法 | 说明 |
|------|------|
| `getText(): string` | 获取全文 |
| `replaceRange(start, end, text)` | 纯文本替换 |
| `replaceRangeWithHtml(start, end, html)` | HTML 替换（插入 chip） |
| `dismissInlineTrigger()` | 关闭内联态 + 命令面板 |
| `dismissInlinePalette()` | 仅关闭命令面板 |
| `insertAtCaret(text)` | 光标处插入 |
| `getCaretOffset(): number` | 光标偏移 |
| `setCaretOffset(offset)` | 设置光标 |
| `focus()` | 聚焦 |

### InlineTriggerResult / InlineTriggerSubmitResult

```ts
type InlineTriggerResult = void | false | string | InlineTriggerSubmitResult

interface InlineTriggerSubmitResult {
  submitPrompt: string
  shortcutClickEcho?: {
    label: string
    action?: string
    prompt?: string
  }
}
```

### InlinePaletteContext

```ts
interface InlinePaletteContext {
  tokenStart: number
  tokenEnd: number
  token: string
  candidates: InlineTriggerSpec[]
}
```

## APIref: 导出清单

```js
import {
  SessionPageView,
  PromptArea,
  InlineCommandPalette,
  MDT_EMBED_PENDING_SESSION_ID,
  provideAgentrtSessionDirectory,
  getAgentrtSessionDirectory,
  readAgentrtDefaultWorkspaceDirectory,
  resolveQueryFileContent,
  ZhDictionary,
} from 'agentrt-chat'
// PromptLifecycleInfo 等为 type-only，见下方 import type
```

```ts
import type {
  SessionPageViewProps,
  PromptAreaProps,
  PromptLifecycleInfo,
  InlineTriggerSpec,
  InlineTriggerContext,
  InlinePopupSlotProps,
  InlineTriggerResult,
  InlineTriggerSubmitResult,
  InlineTriggerSubmitShortcutEcho,
  TitleBarMenuItem,
  ShortcutItem,
  AgentOption,
  ProviderOption,
  PromptInputApi,
} from 'agentrt-chat'
```

| 导出名 | 分类 | 说明 |
|--------|------|------|
| `SessionPageView` | 组件 | 整页会话 |
| `PromptArea` | 组件 | 仅底部输入区（`.View`） |
| `InlineCommandPalette` | 组件 | 命令面板（可独立使用） |
| `MDT_EMBED_PENDING_SESSION_ID` | 常量 | 占位会话 ID `"__mdt_pending__"` |
| `provideAgentrtSessionDirectory` | 函数 | 注册全局 `directory` |
| `getAgentrtSessionDirectory` | 函数 | 读取全局 `directory` |
| `readAgentrtDefaultWorkspaceDirectory` | 函数 | 从环境变量读 `directory` |
| `resolveQueryFileContent` | 函数 | 解析查询文件内容 |
| `ZhDictionary` | 常量 | 内置中文 i18n |
| `PageHandlers` | 类 | 会话页处理器（深度组装用） |
| `PageState` | 类 | 会话页状态（深度组装用） |
| `PageSingletons` | 类 | 会话页单例容器（深度组装用） |
| `SessionPageViewProps` | 类型 | `SessionPageView` props |
| `PromptLifecycleInfo` | 类型 | `{ sessionId }` 生命周期回调入参 |
| `PromptAreaProps` | 类型 | `PromptArea.View` props |
| `InlineTriggerSpec` | 类型 | 触发器声明 |
| `InlineTriggerContext` | 类型 | 触发上下文 |
| `InlinePopupSlotProps` | 类型 | 浮层 props |
| `InlineTriggerResult` | 类型 | `onTrigger` 返回值联合 |
| `InlineTriggerSubmitResult` | 类型 | 直接提交结果 |
| `InlineTriggerSubmitShortcutEcho` | 类型 | shortcut 回显 |
| `PromptInputApi` | 类型 | 输入框 API |
| `TitleBarMenuItem` | 类型 | 标题栏菜单项 |
| `ShortcutItem` | 类型 | 快捷按钮项 |
| `AgentOption` | 类型 | 智能体选项 |
| `ProviderOption` | 类型 | 模型提供商选项 |

> `PageHandlers`、`PageState` 等也可从包根导出，供需要自行组装会话页的宿主使用；一般嵌入场景只需 `SessionPageView`。

---

# 附录

## A. 环境要求

| 项目 | 版本 | 说明 |
|------|------|------|
| **Node.js** | `>= 18`（推荐） | 包为预构建 ESM，消费者无硬性 Node 限制 |
| **Vue** | `^3.5.0` | peer 依赖 |
| **TypeScript** | `~5.8`（可选） | 类型均从入口导出 |
| **Vite** | `^7.0`（推荐） | 消费者可用 Vite 5+ |
| **浏览器** | 现代浏览器 | ES2020+、`color-mix()` |
| **Tailwind CSS** | 无需安装 | 包内已有；宿主若用 Tailwind 4 需注意 class 冲突 |

## B. 近期更新（2026-06）

以下为 6 月以来相对旧版文档的主要变化，供升级参考。

| 功能 | 说明 | 宿主接入点 |
|------|------|-----------|
| **`onPromptStart` / `onPromptStop`** | start=Agent 开始推理（`prompt.start`）；stop=一轮结束且 **去重** | `:on-prompt-start`、`:on-prompt-stop` |
| **底部技能/连接器/数据源** | 输入栏可选扩展选择器，默认隐藏 | `showSkillPicker` 等 |
| **会话中止回调** | 用户点击停止后**同步**通知宿主（abort 之前） | `onSessionAbort` |
| **数字分身 userId** | 请求头携带当前用户 ID | `userId` 或 `VITE_AGENTRT_USER_ID` |
| **bootstrap 附件** | 外部带入首条消息时可附带本地文件 | `bootstrapPromptFiles` |
| **工具错误态 / 滚动 / A2UI** | 内置 UI 优化 | 无需宿主配置 |
| **库打包优化** | peer 依赖外部化 | 宿主需安装 `vue` 等 peer |

> **迁移**：`onSessionIdle` 已移除，请改为 `:on-prompt-stop`，签名仍为 `{ sessionId }`。若需在 Agent **开始输出**时联动，新增 `:on-prompt-start`。

> **包名说明**：自 `f6f46fa` 起，本仓库 npm 包由 **`agentrt-chatmsg-java`** 统一重命名为 **`agentrt-chat`**，CSS 路径为 `agentrt-chat/dist/agentrt-chat.css`。`ihs_agentrt` 分支仍保留旧包名 `agentrt-chatmsg`，两者 API 基本一致，迁移时须同步更新 `package.json` 依赖与样式 import。

## C. 常见问题

### C.1 页面无样式

入口未执行 `import 'agentrt-chat/dist/agentrt-chat.css'`。

### C.2 接口报 directory 缺失

未调用 `provideAgentrtSessionDirectory`，或回调返回了空字符串。

### C.3 bootstrap 首条没有自动发出

须同时满足：`embedFirstTurnCreateSession`、`sessionId` 为占位 ID、`bootstrapPromptText` 非空（或 `bootstrapPromptFiles` 有文件），并在收到 `bootstrapPromptConsumed` 后清空状态。

### C.4 `@` / `/` 弹窗一点就关

浮层根节点缺少 `data-chatmsg-inline-ui` 属性。

### C.5 路由跳转后补发消息没有思考态/流

不要直连 `prompt_async`。用 `onPromptSubmitReady` 返回的 `submitText` 发送。

### C.6 想要完全自定义欢迎页

使用 `newSessionView` + `welcomeSubmit`，见 [第 8 章](#8-自定义欢迎页)。

### C.7 模型/智能体列表为空

检查 `directory` 与 `/agentrt/agent`、`/agentrt/provider` 接口；也可手动传入 `agents`/`providers` 绕过自动拉取。

### C.8 auto-flow 停止后仍继续发消息

确认已绑定 `:on-session-abort`，在回调内**同步**取消编排器，见 [§7.3 SessionPageView — prompt 轮次](#73-sessionpageview--prompt-轮次)。

### C.9 右侧面板 / agent 执行完成后未刷新

确认已绑定 `:on-prompt-stop`（非旧版 `on-session-idle`），在回调中刷新业务数据，见 [§7.3 SessionPageView — prompt 轮次](#73-sessionpageview--prompt-轮次)。

### C.10 `onPromptStop` 被调用多次

`0.5.2+` 已在 SSE 层对 `session.status idle`、`prompt.complete`、`prompt_error` 合并去重，**每轮应只触发 1 次**。若仍异常，请确认使用的是新版 `agentrt-chat` 且未同时监听已废弃的 `onSessionIdle`。

### C.11 想在「点击发送」时就刷新 UI

`onPromptStart` 在 **Agent 开始推理**（`prompt.start`）时触发，不是点击发送、也不是首字输出。发送前请用 `preparePromptSubmit`；点击发送的 UI 事件仅在独立 `PromptArea.View` 的 `onSubmit` 中可得。

---

排查接入问题时，建议附带：`directory`、`sessionId`、是否开启 `embedFirstTurnCreateSession`，以及浏览器 `/agentrt` 请求是否成功。