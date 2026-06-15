import { app, BrowserWindow } from 'electron';
import { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT } from './main/window/MainWindow';
import { registerAllHandlers } from './main/ipc/handlers';
import { backendProcess } from './main/backend/BackendProcess';
import { backendConfig } from './main/backend/BackendConfig';
import { updateManager } from './main/update/UpdateManager';
import { initTray, updateTrayIcon, updateTrayMenu } from './main/tray/TrayManager';
import { notificationBridge } from './main/notify/NotificationBridge';

declare const MAIN_WINDOW_VITE_DEV_SERVER_URL: string | undefined;
declare const MAIN_WINDOW_VITE_NAME: string | undefined;

// ── Single instance lock ──────────────────────────────────────────────────

const gotTheLock = app.requestSingleInstanceLock();

if (!gotTheLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    mainWindow.show();
  });

  // ── App lifecycle ──────────────────────────────────────────────────────

  app.whenReady().then(async () => {
    // Create the frameless BrowserWindow
    const win = mainWindow.create();

    // Register IPC handlers (needs BrowserWindow reference)
    registerAllHandlers(win);

    // Initialize system tray
    initTray();

    // Start periodic update checks (1 hour interval)
    updateManager.startPeriodicCheck();

    // Load Vue shell UI
    if (MAIN_WINDOW_VITE_DEV_SERVER_URL) {
      mainWindow.loadShellUI(MAIN_WINDOW_VITE_DEV_SERVER_URL);
    } else {
      mainWindow.loadShellUI();
    }

    // ── Backend initialization ───────────────────────────────────────────

    const mode = backendConfig.getMode();
    const backendUrl = backendConfig.getBackendUrl();

    if (mode === 'local') {
      // Attach error listener before start to avoid unhandled EventEmitter error
      backendProcess.on('error', (msg: string) => {
        console.warn('[main] Backend error:', msg);
      });

      // Start local Java backend
      const started = backendProcess.start();
      if (!started) {
        console.warn('[main] Backend start failed (JAR not found in dev mode?)');
        // In dev mode without a JAR, let loadChatmsg() pick the dev URL (http://localhost:3700).
        // In production without a JAR, use the backend URL (backend will be running externally).
        if (MAIN_WINDOW_VITE_DEV_SERVER_URL) {
          mainWindow.loadChatmsg(); // Uses CHATMSG_DEV_URL = http://localhost:3700
          // In dev mode, the backend may be running externally.
          // Start external health polling to detect if it's reachable.
          backendProcess.startExternalHealthCheck();
        } else {
          mainWindow.loadChatmsg(backendUrl);
        }
        // Dev mode: BrowserView may load later, start monitoring with delay
        notificationBridge.startMonitoringDelayed();
        updateTrayIcon(false);
        updateTrayMenu('未连接');
      } else {
        updateTrayIcon(false);
        updateTrayMenu('启动中');
      }

      // Wait for backend to become healthy before loading chatmsg
      // Only reload chatmsg in production (when locally-spawned backend serves frontend).
      // In dev mode, chatmsg is already loaded from dev server (localhost:3700)
      // and should NOT be replaced with the backend URL (localhost:5700).
      if (!MAIN_WINDOW_VITE_DEV_SERVER_URL) {
        backendProcess.on('healthy', () => {
          console.log('[main] Backend is healthy, loading chatmsg');
          mainWindow.loadChatmsg(backendConfig.getBackendUrl());
          notificationBridge.startMonitoring();
        });
      }
    } else {
      // Remote mode: validate connectivity, then load chatmsg
      const reachable = await backendProcess.checkRemote(backendUrl);
      if (reachable) {
        mainWindow.loadChatmsg(backendUrl);
        notificationBridge.startMonitoring();
        updateTrayIcon(true);
        updateTrayMenu('运行中');
      } else {
        console.warn('[main] Remote backend not reachable:', backendUrl);
        // Still attempt to load — the view will show an error page
        mainWindow.loadChatmsg(backendUrl);
        notificationBridge.startMonitoringDelayed();
        updateTrayIcon(false);
        updateTrayMenu('未连接');
      }
    }

    // ── Tray updates + renderer push on backend status changes ───────────

    backendProcess.on('healthy', () => {
      updateTrayIcon(true);
      updateTrayMenu('运行中');
      // Push backend status to renderer so TitleBar/StatusBar update immediately
      const win = mainWindow.getWin();
      if (win) win.webContents.send('backend:status', backendProcess.getStatus());
    });

    backendProcess.on('unhealthy', () => {
      updateTrayIcon(false);
      updateTrayMenu('未连接');
      const win = mainWindow.getWin();
      if (win) win.webContents.send('backend:status', backendProcess.getStatus());
    });

    backendProcess.on('state', (state: string) => {
      // Map backend state to tray menu text
      const stateMap: Record<string, string> = {
        stopped: '已停止',
        starting: '启动中',
        running: '运行中',
        error: '异常',
      };
      updateTrayMenu(stateMap[state] ?? '未连接');
      // Push backend status to renderer on every state change
      const win = mainWindow.getWin();
      if (win) win.webContents.send('backend:status', backendProcess.getStatus());
    });

    // macOS: re-create window on dock click
    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) {
        const newWin = mainWindow.create();
        registerAllHandlers(newWin);
        mainWindow.loadShellUI();
        // Re-load chatmsg with current backend URL
        mainWindow.loadChatmsg(backendConfig.getBackendUrl());
      } else {
        mainWindow.show();
      }
    });
  });

  // Mark app as quitting so close handler doesn't hide-to-tray
  app.on('before-quit', async () => {
    (app as any).isQuitting = true;
    // Stop notification monitoring
    notificationBridge.stopMonitoring();
    // Stop the backend process before quitting
    await backendProcess.stop();
  });

  // macOS: don't quit when all windows are hidden (tray keeps app alive)
  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') {
      app.quit();
    }
  });
}

// Export for use by TrayManager, NotificationBridge, etc.
export { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT, backendProcess, backendConfig, updateManager, notificationBridge };
