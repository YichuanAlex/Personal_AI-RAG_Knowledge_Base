import { BrowserWindow } from 'electron';
import path from 'path';

declare const MAIN_WINDOW_VITE_DEV_SERVER_URL: string | undefined;
declare const MAIN_WINDOW_VITE_NAME: string | undefined;

let settingsWin: BrowserWindow | null = null;

/** Open the settings panel as a separate BrowserWindow (child of main). */
export function openSettings(parentWin: BrowserWindow): void {
  if (settingsWin) {
    settingsWin.focus();
    return;
  }

  settingsWin = new BrowserWindow({
    width: 340,
    height: 560,
    parent: parentWin,
    modal: false,
    frame: false,
    resizable: false,
    show: false,
    title: '设置',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      sandbox: true,
      nodeIntegration: false,
    },
  });

  settingsWin.once('ready-to-show', () => {
    settingsWin!.show();
  });

  settingsWin.on('close', () => {
    settingsWin = null;
  });

  // Load the same renderer entry point with ?view=settings query param
  // The renderer.ts will mount SettingsPanel instead of App when it sees this param
  if (MAIN_WINDOW_VITE_DEV_SERVER_URL) {
    settingsWin.loadURL(MAIN_WINDOW_VITE_DEV_SERVER_URL + '?view=settings');
  } else {
    settingsWin.loadFile(
      path.join(__dirname, `../renderer/${MAIN_WINDOW_VITE_NAME}/index.html`),
      { query: { view: 'settings' } },
    );
  }
}

export function getSettingsWin(): BrowserWindow | null {
  return settingsWin;
}

export function closeSettings(): void {
  if (settingsWin) {
    settingsWin.close();
    settingsWin = null;
  }
}
