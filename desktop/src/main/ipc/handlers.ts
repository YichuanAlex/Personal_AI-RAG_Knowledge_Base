import { ipcMain, BrowserWindow } from 'electron';
import { mainWindow } from '../window/MainWindow';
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

  // ── Backend placeholders ──────────────────────────────────────────

  handle('backend:getUrl', () => {
    return 'http://localhost:5700';
  });

  handle('backend:getMode', () => {
    return 'local' as const;
  });

  handle('backend:switchMode', (mode) => {
    // TODO: integrate with BackendProcess
    console.log(`[IPC] backend:switchMode → ${mode}`);
  });

  handle('backend:getStatus', () => {
    // TODO: integrate with BackendProcess — return real status
    return 'stopped' as const;
  });

  handle('backend:start', () => {
    // TODO: integrate with BackendProcess
    console.log('[IPC] backend:start');
  });

  handle('backend:stop', () => {
    // TODO: integrate with BackendProcess
    console.log('[IPC] backend:stop');
  });

  // ── Config placeholders ───────────────────────────────────────────

  handle('config:getRemoteUrl', () => {
    // TODO: integrate with electron-store
    return '';
  });

  handle('config:setRemoteUrl', (url) => {
    // TODO: integrate with electron-store
    console.log(`[IPC] config:setRemoteUrl → ${url}`);
  });

  // ── Update placeholders ───────────────────────────────────────────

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

  // ── Notify placeholder ────────────────────────────────────────────

  handle('notify:send', (opts) => {
    // TODO: integrate with NotificationBridge
    console.log('[IPC] notify:send →', opts);
  });
}
