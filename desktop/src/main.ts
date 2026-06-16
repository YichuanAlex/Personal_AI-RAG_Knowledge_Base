import { app, BrowserWindow } from 'electron';
import { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT } from './main/window/MainWindow';
import { registerAllHandlers } from './main/ipc/handlers';
import { backendProcess } from './main/backend/BackendProcess';
import { backendConfig } from './main/backend/BackendConfig';
import { updateManager } from './main/update/UpdateManager';
import { initTray, updateTrayIcon, updateTrayMenu } from './main/tray/TrayManager';
import { notificationBridge } from './main/notify/NotificationBridge';
import { StaticServer } from './main/backend/StaticServer';
import { getSettingsWin } from './main/window/SettingsWindow';
import { logger } from './main/utils/logger';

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

    // Push initial backend status to shell renderer so it knows the state
    // before chatmsg BrowserView is loaded (e.g. "starting" overlay)
    // Wait for shell page to be ready before sending IPC
    const pushInitialStatus = () => {
      win.webContents.send('backend:status', backendProcess.getStatus());
    };
    if (win.webContents.isLoading()) {
      win.webContents.on('dom-ready', pushInitialStatus);
    } else {
      pushInitialStatus();
    }

    // ── Backend initialization ───────────────────────────────────────────

    const mode = backendConfig.getMode();
    const backendUrl = backendConfig.getBackendUrl();
    const isDev = !!MAIN_WINDOW_VITE_DEV_SERVER_URL;

    if (mode === 'local') {
      // Attach error listener before start to avoid unhandled EventEmitter error
      backendProcess.on('error', (msg: string) => {
        logger.warn('[main] Backend error:', msg);
      });

      // Start local Java backend
      const started = backendProcess.start();

      // chatmsgLoaded flag: only load BrowserView once when backend first becomes healthy.
      // Before that, the shell renderer overlay covers the content area (no BrowserView competing).
      let chatmsgLoaded = false;

      if (isDev) {
        // ── Dev mode ───────────────────────────────────────────────────
        // Don't load BrowserView yet — overlay covers content area until backend healthy
        if (!started) {
          // No JAR in dev — start external health polling
          backendProcess.startExternalHealthCheck();
        }
        notificationBridge.startMonitoringDelayed();

        backendProcess.on('healthy', () => {
          if (chatmsgLoaded) return;
          chatmsgLoaded = true;
          logger.info('[main] Backend healthy (dev), loading chatmsg from dev server');
          mainWindow.loadChatmsg(); // Uses CHATMSG_DEV_URL = http://localhost:3700
        });
      } else {
        // ── Production mode ──────────────────────────────────────────
        // Start StaticServer to serve chatmsg SPA + proxy /agentrt/ to backend
        staticServer.configure(backendConfig.getLocalPort(), 3700);

        try {
          await staticServer.start();
          notificationBridge.startMonitoring();
        } catch (err) {
          logger.error('[main] Failed to start StaticServer:', err);
          notificationBridge.startMonitoringDelayed();
        }

        // Don't load BrowserView yet — overlay covers content area until backend healthy
        backendProcess.on('healthy', () => {
          if (chatmsgLoaded) return;
          chatmsgLoaded = true;
          const chatmsgUrl = staticServer.getUrl();
          logger.info('[main] Backend healthy, loading chatmsg from', chatmsgUrl);
          mainWindow.loadChatmsg(chatmsgUrl);

          // Verify BrowserView loaded (delayed check since webContents may need time)
          setTimeout(() => {
            const bv = mainWindow.getChatmsgWebContents();
            if (bv) {
              logger.info('[main] WebContentsView URL after 1s:', bv.getURL());
            } else {
              logger.error('[main] WebContentsView webContents is null after loadChatmsg!');
            }
          }, 1000);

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

    /** Push backend status to both main and settings windows */
    function pushBackendStatus(): void {
      const status = backendProcess.getStatus();
      const win = mainWindow.getWin();
      if (win) win.webContents.send('backend:status', status);
      const settingsWin = getSettingsWin();
      if (settingsWin) settingsWin.webContents.send('backend:status', status);
    }

    backendProcess.on('healthy', () => {
      logger.info('[main] Global healthy event fired');
      updateTrayIcon(true);
      updateTrayMenu('运行中');
      pushBackendStatus();

      // Reload chatmsg page after backend restart (first healthy is handled by
      // the local chatmsgLoaded closures above; this handles subsequent restarts)
      if (backendProcess.needsChatmsgReload) {
        backendProcess.needsChatmsgReload = false;
        mainWindow.reloadChatmsg();
      }
    });

    backendProcess.on('unhealthy', () => {
      updateTrayIcon(false);
      updateTrayMenu('未连接');
      pushBackendStatus();
    });

    backendProcess.on('state', (state: string) => {
      const stateMap: Record<string, string> = {
        stopped: '已停止',
        starting: '启动中',
        running: '运行中',
        error: '异常',
      };
      updateTrayMenu(stateMap[state] ?? '未连接');
      pushBackendStatus();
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
