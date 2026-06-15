import { app, BrowserWindow } from 'electron';
import { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT } from './main/window/MainWindow';
import { registerAllHandlers } from './main/ipc/handlers';
import { backendProcess } from './main/backend/BackendProcess';
import { backendConfig } from './main/backend/BackendConfig';
import { updateManager } from './main/update/UpdateManager';
import { initTray, updateTrayIcon, updateTrayMenu } from './main/tray/TrayManager';
import { notificationBridge } from './main/notify/NotificationBridge';
import { StaticServer } from './main/backend/StaticServer';

declare const MAIN_WINDOW_VITE_DEV_SERVER_URL: string | undefined;
declare const MAIN_WINDOW_VITE_NAME: string | undefined;

const staticServer = new StaticServer();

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
    const isDev = !!MAIN_WINDOW_VITE_DEV_SERVER_URL;

    if (mode === 'local') {
      // Attach error listener before start to avoid unhandled EventEmitter error
      backendProcess.on('error', (msg: string) => {
        console.warn('[main] Backend error:', msg);
      });

      // Start local Java backend
      const started = backendProcess.start();

      if (isDev) {
        // ── Dev mode ───────────────────────────────────────────────────
        // chatmsg is served by Vite dev server at http://localhost:3700
        mainWindow.loadChatmsg(); // Uses CHATMSG_DEV_URL = http://localhost:3700

        if (!started) {
          // No JAR in dev — start external health polling
          backendProcess.startExternalHealthCheck();
        }
        notificationBridge.startMonitoringDelayed();
      } else {
        // ── Production mode ──────────────────────────────────────────
        // Start StaticServer to serve chatmsg SPA + proxy /agentrt/ to backend
        staticServer.configure(backendConfig.getLocalPort(), 3700);

        try {
          const staticPort = await staticServer.start();
          mainWindow.loadChatmsg(`http://127.0.0.1:${staticPort}`);
          notificationBridge.startMonitoring();
        } catch (err) {
          console.error('[main] Failed to start StaticServer:', err);
          // Fallback: try loading directly from backend (won't work unless backend serves frontend)
          mainWindow.loadChatmsg(backendUrl);
          notificationBridge.startMonitoringDelayed();
        }

        // When backend becomes healthy, reload chatmsg from StaticServer URL
        backendProcess.on('healthy', () => {
          const chatmsgUrl = staticServer.getUrl();
          console.log('[main] Backend is healthy, loading chatmsg from', chatmsgUrl);
          mainWindow.loadChatmsg(chatmsgUrl);
          notificationBridge.startMonitoring();
        });

        if (!started) {
          updateTrayIcon(false);
          updateTrayMenu('未连接');
        } else {
          updateTrayIcon(false);
          updateTrayMenu('启动中');
        }
      }
    } else {
      // ── Remote mode ─────────────────────────────────────────────────
      const reachable = await backendProcess.checkRemote(backendUrl);
      if (reachable) {
        mainWindow.loadChatmsg(backendUrl);
        notificationBridge.startMonitoring();
        updateTrayIcon(true);
        updateTrayMenu('运行中');
      } else {
        console.warn('[main] Remote backend not reachable:', backendUrl);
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
      const stateMap: Record<string, string> = {
        stopped: '已停止',
        starting: '启动中',
        running: '运行中',
        error: '异常',
      };
      updateTrayMenu(stateMap[state] ?? '未连接');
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
    notificationBridge.stopMonitoring();
    await staticServer.stop();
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
export { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT, backendProcess, backendConfig, updateManager, notificationBridge, staticServer };
