import { app, Tray, Menu, nativeImage } from 'electron';
import path from 'path';
import { mainWindow } from '../window/MainWindow';
import { backendProcess } from '../backend/BackendProcess';
import { updateManager } from '../update/UpdateManager';
import { trayLogger } from '../utils/logger';
import { BackendState } from '../ipc/channels';

// ── Icon path resolution ──────────────────────────────────────────────────

/**
 * Resolve the tray icon path. In packaged mode the icon is in
 * process.resourcesPath/static/; in dev mode it falls back to the
 * local project resources/static/ directory.
 */
function resolveIconPath(filename: string): string {
  if (app.isPackaged) {
    // Packaged: icons are at process.resourcesPath/static/
    return path.join(process.resourcesPath, 'static', filename);
  }
  // Dev mode: use the project root (where package.json lives)
  // app.getAppPath() returns .vite/build/main.js in dev, so go up two levels
  const projectRoot = path.join(app.getAppPath(), '..', '..');
  return path.join(projectRoot, 'resources', 'static', filename);
}

function loadIcon(filename: string): Electron.NativeImage {
  const iconPath = resolveIconPath(filename);
  return nativeImage.createFromPath(iconPath);
}

// ── Tray instance ─────────────────────────────────────────────────────────

let tray: Tray | null = null;

// ── Status text for menu ──────────────────────────────────────────────────

let currentStatusText = '未连接';

// ── Status text mapping ───────────────────────────────────────────────────

function stateToStatusText(state: BackendState): string {
  switch (state) {
    case 'running':
      return '运行中';
    case 'starting':
      return '启动中';
    case 'stopped':
      return '已停止';
    case 'error':
      return '异常';
    default:
      return '未连接';
  }
}

// ── Menu builder ──────────────────────────────────────────────────────────

function buildContextMenu(): Menu {
  return Menu.buildFromTemplate([
    { label: '显示窗口', click: () => mainWindow.show() },
    { label: `后端: ${currentStatusText}`, enabled: false }, // status indicator (non-clickable)
    { label: '检查更新', click: () => {
      updateManager.check().catch((err) => {
        trayLogger.warn('Update check failed:', err.message);
      });
    }},
    { type: 'separator' },
    { label: '退出', click: () => {
      (app as any).isQuitting = true;
      app.quit();
    }},
  ]);
}

// ── Public API ────────────────────────────────────────────────────────────

/**
 * Initialize the system tray: create Tray with icon, set tooltip,
 * build context menu, and set up click/double-click handlers.
 */
export function initTray(): void {
  const icon = loadIcon('tray-16.png');

  tray = new Tray(icon);
  tray.setToolTip('AgentRT');

  // Build initial context menu
  tray.setContextMenu(buildContextMenu());

  // Click (single) → show window
  tray.on('click', () => {
    mainWindow.show();
  });

  // Double-click → show window
  tray.on('double-click', () => {
    mainWindow.show();
  });

  // Sync initial status from backend
  const state = backendProcess.getState();
  currentStatusText = stateToStatusText(state);
  tray.setContextMenu(buildContextMenu());

  trayLogger.info('Tray initialized');
}

/**
 * Update the tray icon based on backend health.
 * healthy=true → green tray-16.png, healthy=false → red tray-16-error.png
 */
export function updateTrayIcon(healthy: boolean): void {
  if (!tray) return;

  const filename = healthy ? 'tray-16.png' : 'tray-16-error.png';
  const icon = loadIcon(filename);
  tray.setImage(icon);
}

/**
 * Rebuild the tray context menu with updated backend status text.
 */
export function updateTrayMenu(statusText: string): void {
  if (!tray) return;

  currentStatusText = statusText;
  tray.setContextMenu(buildContextMenu());
}

/**
 * Destroy the tray (called on app quit to clean up).
 */
export function destroyTray(): void {
  if (tray) {
    tray.destroy();
    tray = null;
  }
}
