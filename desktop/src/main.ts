import { app, BrowserWindow } from 'electron';
import { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT } from './main/window/MainWindow';
import { registerAllHandlers } from './main/ipc/handlers';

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

  app.whenReady().then(() => {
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

    // Load chatmsg BrowserView
    mainWindow.loadChatmsg();

    // macOS: re-create window on dock click
    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) {
        const newWin = mainWindow.create();
        registerAllHandlers(newWin);
        mainWindow.loadShellUI();
        mainWindow.loadChatmsg();
      } else {
        mainWindow.show();
      }
    });
  });

  // Mark app as quitting so close handler doesn't hide-to-tray
  app.on('before-quit', () => {
    (app as any).isQuitting = true;
  });

  // macOS: don't quit when all windows are hidden (tray keeps app alive)
  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') {
      app.quit();
    }
  });
}

// Export for use by TrayManager, NotificationBridge, etc.
export { mainWindow, TITLEBAR_HEIGHT, STATUSBAR_HEIGHT };
