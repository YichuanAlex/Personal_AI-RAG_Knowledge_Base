# AgentRT Desktop Client — 设计文档

> 日期: 2026-06-15
> 状态: 已审批
> 架构方案: Electron Forge + 极简壳子 (方案 B)

## 1. 项目定位

**核心定位**: Web 容器 + 轻量原生增强

将 AgentRT 的 Web 界面 (chatmsg) 包装成可安装的桌面应用，添加原生增强功能（系统托盘、自动更新、自定义窗口控件、桌面通知），不改 chatmsg 代码。

**目标平台**: Windows (x64) + macOS (Intel + ARM)，Linux (x64 + ARM) 按需

**后端连接**: 双模式 — 内嵌本地后端 (spawn fat JAR) 或连接远程后端，通过配置切换

**技术栈**: Electron Forge + Vue 3 + Vite + TypeScript

## 2. 项目结构

```
desktop/
  src/
    main/                     # Electron 主进程 (TypeScript)
      index.ts                # 入口：app 生命周期 + 窗口创建
      ipc/                    # IPC 层
        channels.ts           # 所有 IPC 通道定义 (typed)
        handlers.ts           # 主进程 IPC handler 注册
      backend/                # 后端管理
        BackendProcess.ts     # 子进程管理 (spawn/health/stop)
        BackendConfig.ts      # 双模式配置 (local/remote)
      window/                 # 窗口管理
        MainWindow.ts         # 主窗口创建 + BrowserView 挂载
        WindowControls.ts     # 自定义标题栏尺寸计算
      tray/                   # 系统托盘
        TrayManager.ts        # Tray 创建/菜单/事件
      update/                 # 自动更新
        UpdateManager.ts      # 检测/下载/安装/强制更新
      notify/                 # 桌面通知
        NotificationBridge.ts # AgentRT 通知 → 系统 Notification
      utils/                  # 工具
        logger.ts             # electron-log wrapper
        paths.ts              # app 路径常量
    preload/
      index.ts                # contextBridge.exposeInMainWorld — typed API
    renderer/                 # 渲染进程 (极简 Vue 3)
      index.html              # 入口 HTML
      main.ts                 # Vue app 创建
      App.vue                 # 根组件：标题栏 + BrowserView 容器
      components/
        TitleBar.vue          # 自定义标题栏 (拖拽/最小化/最大化/关闭)
        StatusBar.vue         # 状态栏 (后端状态、更新提示)
        SettingsPanel.vue     # 设置面板 (后端地址、模式切换)
  forge.config.ts             # Electron Forge 配置
  vite.main.config.ts         # 主进程 Vite 配置
  vite.preload.config.ts      # Preload Vite 配置
  vite.renderer.config.ts     # 渲染进程 Vite 配置
  package.json
  tsconfig.json
  tsconfig.main.json
  tsconfig.preload.json
  tsconfig.renderer.json
```

**关键设计决策**:

1. **渲染进程极简** — 只有 3 个 Vue 组件 (TitleBar、StatusBar、SettingsPanel)。核心内容由 BrowserView 加载 chatmsg URL，Vue 不渲染对话界面本身。不做路由、不做 Pinia 状态管理。

2. **三进程分离构建** — Electron Forge Vite 插件分别配置 main/preload/renderer 构建，每个进程有独立 tsconfig，确保 preload 不引入主进程模块。

3. **模块化主进程** — 每个原生功能独立模块 (tray/、update/、notify/、backend/)，互不依赖，通过 IPC 通信。

## 3. 主进程架构 & 后端管理

### 主进程入口 (`main/index.ts`)

```typescript
app.on('ready', async () => {
  // 1. 初始化路径 & 日志
  // 2. 单实例锁定 (app.requestSingleInstanceLock)
  // 3. 创建主窗口 (MainWindow.create())
  // 4. 初始化托盘 (TrayManager.init())
  // 5. 注册 IPC handlers (handlers.registerAll())
  // 6. 如果是 local 模式 → 启动后端 (BackendProcess.start())
  // 7. 挂载 BrowserView 加载 chatmsg
  // 8. 启动更新检查 (UpdateManager.startPeriodicCheck())
});
```

### BackendProcess — 双模式后端管理

```typescript
class BackendProcess extends EventEmitter {
  private child: ChildProcess | null;
  private mode: 'local' | 'remote';
  private config: BackendConfig;
  private healthCheckTimer: NodeJS.Timer | null;

  // Local 模式
  async start(): Promise<void>     // spawn java -jar agentrt.jar
  async stop(): Promise<void>      // SIGTERM → 30s timeout → SIGKILL
  async healthCheck(): boolean     // GET /agentrt/actuator/health until UP

  // Remote 模式
  async connect(): Promise<void>   // 测试远程 URL 可达性
  async getBackendUrl(): string    // 返回当前后端地址 (local 或 remote)

  // 双模式切换
  async switchMode(mode): Promise<void>
    // local→remote: stop child; remote→local: start child

  // 生命周期事件
  on('started',  (port: number) => void)
  on('stopped',  () => void)
  on('error',    (err: Error) => void)
  on('healthy',  () => void)
  on('unhealthy',() => void)
}
```

**Local 模式启动流程**:
1. 从 `app.getPath('userData')/backend/` 找到 fat JAR (首次运行时从 extraResources 解压)
2. `child_process.spawn('java', ['-jar', jarPath, '--server.port=${port}'])`
3. 每 2 秒 `GET http://localhost:${port}/agentrt/actuator/health` 直到返回 `{"status":"UP"}`
4. 通知渲染进程后端就绪 → BrowserView 加载 `http://localhost:${port}/chatmsg`
5. `app.on('before-quit')` → `stop()` 确保子进程随主进程退出

**Remote 模式流程**:
1. 从配置读取后端 URL (如 `http://192.168.1.100:5700`)
2. 可达性检查 (同 health check)
3. BrowserView 直接加载远程 URL

**配置存储**: 模式和 URL 存在 `electron-store` (加密本地存储)，默认 local 模式，用户在 SettingsPanel 切换。

## 4. IPC 架构 — 类型安全

### Typed IPC 通道 (`ipc/channels.ts`)

用 TypeScript discriminated union 建立类型契约，替代参考项目的字符串常量通道名:

```typescript
export interface IpcChannels {
  // 窗口控制
  'window:minimize':      { arg: void;    return: void };
  'window:maximize':      { arg: void;    return: void };
  'window:close':         { arg: void;    return: void };
  'window:isMaximized':   { arg: void;    return: boolean };

  // 后端管理
  'backend:getUrl':       { arg: void;    return: string };
  'backend:getMode':      { arg: void;    return: 'local' | 'remote' };
  'backend:switchMode':   { arg: 'local' | 'remote'; return: string };
  'backend:getStatus':    { arg: void;    return: BackendStatus };

  // 设置
  'config:get':           { arg: string;  return: any };
  'config:set':           { arg: { key: string; value: any }; return: void };

  // 更新
  'update:check':         { arg: void;    return: UpdateCheckResult };
  'update:download':      { arg: void;    return: void };
  'update:install':       { arg: void;    return: void };

  // 通知
  'notify:send':          { arg: NotifyOptions; return: void };
}

type IpcChannelName = keyof IpcChannels;
type IpcArg<K extends IpcChannelName> = IpcChannels[K]['arg'];
type IpcReturn<K extends IpcChannelName> = IpcChannels[K]['return'];
```

### Preload 暴露 (`preload/index.ts`)

```typescript
const api = {
  invoke<K extends IpcChannelName>(channel: K, arg: IpcArg<K>): Promise<IpcReturn<K>>;
  send<K extends IpcChannelName>(channel: K, arg: IpcArg<K>): void;
  on(channel: string, callback: (...args: any[]) => void): () => void;
};

contextBridge.exposeInMainWorld('electronAPI', api);
```

渲染进程使用:
```typescript
const url = await window.electronAPI.invoke('backend:getUrl');      // TS: 返回 string
await window.electronAPI.invoke('backend:switchMode', 'remote');    // TS: 参数 'local'|'remote'
window.electronAPI.send('window:minimize');                          // 无参数，无返回
```

**对比参考项目的改进**: 参考项目用 `window.$electron.sendingTwoWay('event-key', data)` 字符串通道名无类型约束，我们用 TypeScript 编译时检查参数和返回类型。

## 5. 窗口管理 & 渲染层 UI

### MainWindow (`window/MainWindow.ts`)

```typescript
class MainWindow {
  private win: BrowserWindow;
  private browserView: BrowserView;

  create(): void {
    this.win = new BrowserWindow({
      width: 1200, height: 800,
      frame: false,
      titleBarStyle: 'hidden',      // Mac: 保留原生交通灯按钮区域
      webPreferences: {
        preload: path.join(__dirname, 'preload.js'),
        contextIsolation: true,
        sandbox: true,
      }
    });

    // 加载渲染进程的 shell UI
    this.win.loadFile('renderer/index.html');

    // 创建 BrowserView 挂载 chatmsg
    this.browserView = new BrowserView({
      webPreferences: { contextIsolation: true }
    });
    this.win.addBrowserView(this.browserView);
    this.layoutBrowserView();
  }

  // BrowserView 填充标题栏以下区域
  private layoutBrowserView(): void {
    const bounds = this.win.getBounds();
    const titleBarHeight = 40;
    this.browserView.setBounds({
      x: 0, y: titleBarHeight,
      width: bounds.width,
      height: bounds.height - titleBarHeight
    });
  }

  onResize(): void { this.layoutBrowserView(); }
}
```

### 渲染进程组件

**App.vue** — 根组件:
```vue
<template>
  <div class="shell">
    <TitleBar />
    <StatusBar />
  </div>
</template>
```

**TitleBar.vue** — 自定义标题栏 (40px):
- macOS 保留原生交通灯按钮 (`titleBarStyle: 'hidden'`)
- Windows/Linux 用自定义按钮 (最小化/最大化/关闭)
- 拖拽区域用于移动窗口
- 包含后端连接状态指示 (BackendStatusBadge)

**StatusBar.vue** — 底部状态栏:
- 后端状态文字 ("本地后端运行中" / "远程后端已连接")
- 更新提示 ("新版本可用 → 点击更新")
- 设置按钮 (打开 SettingsPanel)

**SettingsPanel.vue** — 弹出式设置面板:
- 后端模式切换 (Local / Remote)
- 远程后端 URL 输入
- 自动更新开关

### 为什么用 BrowserView 而不是 webview?

- BrowserView 由主进程控制，渲染进程无法直接操作 → 安全性更好
- BrowserView 和 BrowserWindow 共享渲染进程线程 → 性能更好
- webview 已被 Electron 团队标记为不推荐 (安全风险更大)

## 6. 系统托盘

### TrayManager (`tray/TrayManager.ts`)

```typescript
class TrayManager {
  private tray: Tray;

  init(): void {
    this.tray = new Tray(iconPath);
    const contextMenu = Menu.buildFromTemplate([
      { label: '显示窗口',  click: () => mainWindow.show() },
      { label: '后端状态',  type: 'submenu', submenu: statusMenu },
      { type: 'separator' },
      { label: '检查更新',  click: () => ipcSend('update:check') },
      { label: '设置',      click: () => ipcSend('show:settings') },
      { type: 'separator' },
      { label: '退出',      click: () => app.quit() },
    ]);
    this.tray.setContextMenu(contextMenu);
    this.tray.on('double-click', () => mainWindow.show());
  }

  updateIcon(status: BackendStatus): void;
    // 绿色图标 = 健康, 红色图标 = 离线
}
```

**行为**:
- 点击关闭按钮 → 窗口隐藏到托盘 (不退出)，托盘菜单 "退出" 才真正退出
- 双击托盘图标 → 恢复窗口
- 托盘图标根据后端状态变化 (绿色=健康、红色=离线)

## 7. 自动更新

### UpdateManager (`update/UpdateManager.ts`)

```typescript
class UpdateManager {
  private autoUpdater: AppAutoUpdater;  // electron-updater

  startPeriodicCheck(interval: number = 3600000): void;  // 每小时

  async check(): Promise<UpdateCheckResult>;
  async download(): Promise<void>;
    // 进度通过 IPC 推送到渲染进程 → StatusBar 显示进度条
  async install(): Promise<void>;
}
```

**更新策略**:
- 检查频率: 每小时自动 + 启动时检查一次
- 更新源: 通用 HTTP 服务器 (electron-updater generic provider)
- **强制更新**: 从 latest.yml 读取 forceUpdateTime，超过强制时间 → 15 分钟倒计时弹窗 → 最后 1 分钟锁定界面 → 自动退出安装
- macOS: 下载 .dmg 提示用户手动安装 (Electron 不支持 macOS 自动替换)
- Windows: NSIS 安装器自动替换

## 8. 桌面通知

### NotificationBridge (`notify/NotificationBridge.ts`)

```typescript
class NotificationBridge {
  init(): void {
    // 监听 BrowserView (chatmsg) 的 console 输出
    chatmsgView.webContents.on('console-message', (event, level, message) => {
      if (message.startsWith('notify:')) {
        const opts = JSON.parse(message.slice(7));
        this.sendNotification(opts);
      }
    });
  }

  sendNotification(opts: { title: string; body: string; icon?: string }): void {
    const notification = new Notification(opts);
    notification.on('click', () => mainWindow.show());
    notification.show();
  }
}
```

**不改 chatmsg 代码的通知触发方案**:
- chatmsg 已有 `useNotifyAfterTimeout` 机制 (浏览器 Notification API)
- 桌面客户端中浏览器通知不显示 (BrowserView 不支持浏览器 Notification)
- 方案: 监听 BrowserView 的 console 输出作为通知触发信号 — chatmsg 无需改动
- 替代方案: 监听后端 SSE 事件中的 interact.* 事件

## 9. 构建与打包

### Electron Forge 配置 (`forge.config.ts`)

```typescript
export default {
  packagerConfig: {
    name: 'AgentRT',
    icon: path.resolve('assets/icon'),
    asar: true,
    extraResources: [
      { from: 'resources/backend/', to: 'backend/', filter: ['**/*.jar'] },
      { from: 'static/', to: 'static/' },
    ],
    osxSign: { identity: 'Developer ID Application: ...' },
    osxNotarize: { toolPath: '/usr/bin/notarytool' },
  },
  makers: [
    new MakerSquirrel({ name: 'AgentRT', setupIcon: 'assets/icon.ico' }),
    new MakerDMG({ background: 'assets/dmg-background.png' }),
    new MakerAppImage(),
  ],
  plugins: [
    new VitePlugin({
      main: { config: 'vite.main.config.ts' },
      preload: { config: 'vite.preload.config.ts' },
      renderer: { config: 'vite.renderer.config.ts' },
    }),
  ],
};
```

### 开发体验

- **热重载**: Electron Forge Vite 插件支持主进程和渲染进程热重载
- **调试**: 主进程用 VS Code launch config，渲染进程用 Chrome DevTools
- **chatmsg 开发模式**: 开发时 BrowserView 加载 `http://localhost:3700`，生产加载后端 URL
- **双后端测试**: Local 模式自动 spawn agt2java; Remote 模式在 SettingsPanel 输入远程 URL

### 打包产物

| 平台 | 格式 | 大小估计 | 备注 |
|------|------|----------|------|
| Windows | NSIS .exe | ~180MB | 包含 Electron + 可选 fat JAR |
| macOS | DMG | ~200MB | Apple 签名 + 公证 |
| Linux | AppImage | ~180MB | 无签名要求 |

**fat JAR 策略**: 默认打包不含 fat JAR (减小包体) → 用户首次启动 local 模式时提示下载; 可选"完整包"模式: extraResources 包含 fat JAR → 一键安装无需联网。

### 关键配置文件

| 文件 | 作用 |
|------|------|
| `forge.config.ts` | Electron Forge 主配置 |
| `vite.renderer.config.ts` | 渲染进程构建 (Vue 3 + TS) |
| `vite.main.config.ts` | 主进程构建 |
| `vite.preload.config.ts` | preload 构建 |
| `tsconfig.*.json` | 三进程分别的 TS 配置 |
| `package.json` | 依赖、脚本、Forge 插件列表 |

## 10. 与参考项目的对比

| 特性 | 参考项目 (winning-dtc) | 新桌面客户端 |
|------|------------------------|-------------|
| 框架 | Vue 2 + Vue CLI | Vue 3 + Vite + TS |
| 构建 | vue-cli-plugin-electron-builder | Electron Forge + Vite |
| 类型安全 | 无 (纯 JS) | TypeScript typed IPC |
| 前端定位 | 完整 SPA + iframe | 极简 shell + BrowserView |
| 核心原生功能 | TCP 代理隧道 | 后端子进程管理 |
| 窗口模式 | Frameless + 自定义标题栏 | 同 (继承最佳模式) |
| 更新策略 | 强制更新倒计时 | 同 (改进实现) |
| 托盘 | 基本托盘菜单 | 同 + 动态状态图标 |
| 通知 | 无桌面通知 | NotificationBridge |
| 测试 | 无 | TS 类型检查 + 集成测试 |

## 11. 不做的事 (YAGNI)

- **不** 复制参考项目的 TCP 代理隧道功能 (AgentRT 不需要)
- **不** 复制参考项目的多租户切换功能 (由 chatmsg 处理)
- **不** 复制参考项目的黑名单系统 (后端负责)
- **不** 做 Pinia 状态管理 (渲染层不需要)
- **不** 做 Vue Router (渲染层只有一个页面)
- **不** 做 iframe 集成 (用 BrowserView 替代)
- **不** 修改 chatmsg 代码 (严格遵守现有规则)
- **不** 做 CLI 配套工具 (参考项目有 wxp-cli，当前不需要)
