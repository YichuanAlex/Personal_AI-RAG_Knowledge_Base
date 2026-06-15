import { ipcMain, BrowserWindow } from 'electron';
import { mainWindow } from '../window/MainWindow';
import { backendProcess } from '../backend/BackendProcess';
import { backendConfig } from '../backend/BackendConfig';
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

    // Stop current backend if running in local mode
    if (currentMode === 'local') {
      await backendProcess.stop();
    }

    // Switch mode
    backendConfig.setMode(mode);

    // Start or validate backend based on new mode
    if (mode === 'local') {
      backendProcess.start();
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

  // ── Update placeholders ────────────────────────────────────────────

  handle('update:check', () => {
    // TODO: integrate with electron-updater
    return { available: false } as const;
  });

  handle('update:download', () => {
    // TODO: integrate with UpdateManager
    console.log('[IPC] update:download');
  });

  handle('update:install', () => {
    // TODO: integrate with UpdateManager
    console.log('[IPC] update:install');
  });

  handle('update:getProgress', () => {
    // TODO: integrate with UpdateManager
    return null;
  });

  // ── Notify placeholder ──────────────────────────────────────────────

  handle('notify:send', (opts) => {
    // TODO: integrate with NotificationBridge
    console.log('[IPC] notify:send →', opts);
  });
}
