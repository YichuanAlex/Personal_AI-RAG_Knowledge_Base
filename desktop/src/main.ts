import { app, BrowserWindow } from 'electron';
import { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT } from './main/window/MainWindow';
import { registerAllHandlers } from './main/ipc/handlers';
import { backendProcess } from './main/backend/BackendProcess';
import { backendConfig } from './main/backend/BackendConfig';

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
        // In dev mode without a JAR, load chatmsg pointing to an externally
        // running backend instance at the configured port
        mainWindow.loadChatmsg(backendUrl);
      }

      // Wait for backend to become healthy before loading chatmsg
      backendProcess.on('healthy', () => {
        console.log('[main] Backend is healthy, loading chatmsg');
        mainWindow.loadChatmsg(backendConfig.getBackendUrl());
      });
    } else {
      // Remote mode: validate connectivity, then load chatmsg
      const reachable = await backendProcess.checkRemote(backendUrl);
      if (reachable) {
        mainWindow.loadChatmsg(backendUrl);
      } else {
        console.warn('[main] Remote backend not reachable:', backendUrl);
        // Still attempt to load — the view will show an error page
        mainWindow.loadChatmsg(backendUrl);
      }
    }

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
export { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT, backendProcess, backendConfig };
