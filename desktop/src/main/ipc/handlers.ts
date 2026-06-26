import { ipcMain, BrowserWindow, dialog } from 'electron';
import { mainWindow } from '../window/MainWindow';
import { openSettings, closeSettings } from '../window/SettingsWindow';
import { backendProcess } from '../backend/BackendProcess';
import { backendConfig } from '../backend/BackendConfig';
import { updateManager } from '../update/UpdateManager';
import { notificationBridge } from '../notify/NotificationBridge';
import {
  IpcChannelName,
  IpcArg,
  IpcReturn,
  PushEventName,
  PushEventPayload,
} from './channels';

// ── Typed wrappers ─────────────────────────────────────────────────────

/**
 * Typed wrapper for ipcMain.handle (invoke-based, async).
 * The handler receives the arg typed according to the channel definition
 * and must return the typed return value.
 */
export function handle<K extends IpcChannelName>(
  channel: K,
  handler: (arg: IpcArg<K>) => Promise<IpcReturn<K>> | IpcReturn<K>,
): void {
  ipcMain.handle(channel as string, async (_event, arg) => handler(arg));
}

/**
 * Typed wrapper for ipcMain.on (send-based, sync / fire-and-forget).
 */
export function on<K extends IpcChannelName>(
  channel: K,
  handler: (arg: IpcArg<K>) => void,
): void {
  ipcMain.on(channel as string, (_event, arg) => handler(arg));
}

// ── Helper: send push event to renderer ────────────────────────────────

export function pushToRenderer<K extends PushEventName>(
  win: BrowserWindow,
  channel: K,
  payload: PushEventPayload<K>,
): void {
  win.webContents.send(channel as string, payload);
}

// ── Register all handlers ──────────────────────────────────────────────

export function registerAllHandlers(win: BrowserWindow): void {
  // ── Window controls ────────────────────────────────────────────────

  handle('window:minimize', () => {
    win.minimize();
  });

  handle('window:maximize', () => {
    win.maximize();
  });

  handle('window:unmaximize', () => {
    win.unmaximize();
  });

  handle('window:close', () => {
    // Hide to tray via MainWindow singleton (not raw win.hide)
    mainWindow.hide();
  });

  handle('window:isMaximized', () => {
    return win.isMaximized();
  });

  handle('window:reloadChatmsg', () => {
    mainWindow.reloadChatmsg();
  });

  handle('window:toggleDevTools', () => {
    const wc = mainWindow.getChatmsgWebContents();
    if (wc) {
      wc.toggleDevTools();
    }
  });

  // ── Backend management ──────────────────────────────────────────────

  handle('backend:getUrl', () => {
    return backendConfig.getBackendUrl();
  });

  handle('backend:getMode', () => {
    return backendConfig.getMode();
  });

  handle('backend:switchMode', async (mode) => {
    const currentMode = backendConfig.getMode();
    if (currentMode === mode) {
      return backendConfig.getBackendUrl();
    }

    // Stop current backend (also clears health check timer)
    await backendProcess.stop();

    // Switch mode
    backendConfig.setMode(mode);

    // Start or validate backend based on new mode
    if (mode === 'local') {
      // Try to spawn local backend; if no JAR, fall back to external health check
      const started = backendProcess.start();
      if (!started) {
        // No JAR available — start external health polling instead
        // (backend may be running externally, e.g. in dev mode)
        backendProcess.startExternalHealthCheck();
      }
    } else {
      // In remote mode, validate the remote URL
      const remoteUrl = backendConfig.getRemoteUrl();
      if (remoteUrl) {
        const reachable = await backendProcess.checkRemote(remoteUrl);
        if (!reachable) {
          console.warn('[IPC] Remote URL not reachable:', remoteUrl);
        }
      }
    }

    return backendConfig.getBackendUrl();
  });

  handle('backend:getStatus', () => {
    return backendProcess.getStatus();
  });

  handle('backend:start', () => {
    backendProcess.start();
  });

  handle('backend:stop', async () => {
    await backendProcess.stop();
  });

  // ── Config ───────────────────────────────────────────────────────────

  handle('config:getRemoteUrl', () => {
    return backendConfig.getRemoteUrl();
  });

  handle('config:setRemoteUrl', (url) => {
    backendConfig.setRemoteUrl(url);
  });

  handle('config:getDgspacePath', () => {
    return backendConfig.getDgspacePath();
  });

  handle('config:setDgspacePath', (path) => {
    backendConfig.setDgspacePath(path);
  });

  handle('config:selectDgspacePath', async () => {
    const result = await dialog.showOpenDialog(win, {
      properties: ['openDirectory', 'createDirectory'],
      title: '选择数字空间目录',
      defaultPath: backendConfig.getDgspacePathOrDefault(),
    });
    if (result.canceled || result.filePaths.length === 0) {
      return null;
    }
    return result.filePaths[0];
  });

  handle('config:getDefaultDgspacePath', () => {
    return backendConfig.getDgspacePathOrDefault();
  });

  handle('config:getAgentccUrl', () => backendConfig.getAgentccUrl());
  handle('config:setAgentccUrl', (url) => {
    backendConfig.setAgentccUrl(url);
  });
  handle('config:getAgentccUserId', () => backendConfig.getAgentccUserId());
  handle('config:setAgentccUserId', (userId) => {
    backendConfig.setAgentccUserId(userId);
  });
  handle('config:getAgentccHospitalSoid', () => backendConfig.getAgentccHospitalSoid());
  handle('config:setAgentccHospitalSoid', (hospitalSoid) => {
    backendConfig.setAgentccHospitalSoid(hospitalSoid);
  });

  handle('backend:restartForConfig', async () => {
    if (backendConfig.getMode() !== 'local') {
      return backendProcess.getStatus();
    }

    await backendProcess.stop();

    // Mark that chatmsg needs reload after backend becomes healthy again
    backendProcess.needsChatmsgReload = true;

    const started = backendProcess.start();
    if (!started) {
      backendProcess.startExternalHealthCheck();
    }

    return backendProcess.getStatus();
  });

  // ── Update lifecycle ──────────────────────────────────────────────────

  handle('update:check', async () => {
    return updateManager.check();
  });

  handle('update:download', async () => {
    await updateManager.download();
  });

  handle('update:install', () => {
    updateManager.install();
  });

  handle('update:getProgress', () => {
    return updateManager.getProgress();
  });

  // ── Notify ────────────────────────────────────────────────────────────

  handle('notify:send', (opts) => {
    notificationBridge.sendNotification(opts);
  });

  // ── Settings window ──────────────────────────────────────────────────
  // Open settings as a separate BrowserWindow (not overlay) because
  // BrowserView renders on top of BrowserWindow content and would
  // hide any overlay UI.

  on('settings:show', () => {
    const win = mainWindow.getWin();
    if (win) openSettings(win);
  });

  on('settings:hide', () => {
    closeSettings();
  });
}
