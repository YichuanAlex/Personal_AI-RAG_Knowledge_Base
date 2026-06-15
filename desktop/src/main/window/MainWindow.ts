import { app, BrowserWindow, BrowserView } from 'electron';
import path from 'path';

// ── Layout constants ──────────────────────────────────────────────────────

export const TITLEBAR_HEIGHT = 40;
export const STATUSBAR_HEIGHT = 28;

// ── Chatmsg URLs ──────────────────────────────────────────────────────────

const CHATMSG_DEV_URL = 'http://localhost:3700';

// ── MainWindow class ──────────────────────────────────────────────────────

export class MainWindow {
  private win: BrowserWindow | null = null;
  private chatmsgView: BrowserView | null = null;

  /** Create the frameless BrowserWindow with shell UI config. */
  create(): BrowserWindow {
    this.win = new BrowserWindow({
      width: 1200,
      height: 800,
      minWidth: 800,
      minHeight: 600,
      show: false,
      frame: false,
      titleBarStyle: 'hidden', // macOS: keep native traffic lights, hide title bar
      webPreferences: {
        preload: path.join(__dirname, 'preload.js'),
        contextIsolation: true,
        sandbox: true,
        nodeIntegration: false,
      },
    });

    // Re-layout BrowserView on every window resize
    this.win.on('resize', () => this.layoutBrowserView());

    // Hide to tray on close (not quit) — TrayManager will call destroy() on app quit
    this.win.on('close', (e) => {
      if (!(app as any).isQuitting) {
        e.preventDefault();
        this.hide();
      }
    });

    // Show on ready-to-show to prevent white flash
    this.win.once('ready-to-show', () => {
      this.show();
    });

    return this.win;
  }

  /** Load Vue shell UI into the BrowserWindow renderer. */
  loadShellUI(devServerUrl?: string): void {
    if (!this.win) return;

    if (devServerUrl) {
      this.win.loadURL(devServerUrl);
    } else {
      this.win.loadFile(
        path.join(__dirname, `../renderer/${MAIN_WINDOW_VITE_NAME}/index.html`),
      );
    }
  }

  /** Create and attach a BrowserView that loads the chatmsg web frontend. */
  loadChatmsg(url?: string): void {
    if (!this.win) return;

    // Remove existing view if present
    if (this.chatmsgView) {
      this.win.removeBrowserView(this.chatmsgView);
      this.chatmsgView.webContents.close();
      this.chatmsgView = null;
    }

    // In dev mode use the dev server URL; in production the URL must be
    // provided explicitly (from BackendConfig) — there is no fallback.
    const targetUrl = url ?? (MAIN_WINDOW_VITE_DEV_SERVER_URL ? CHATMSG_DEV_URL : '');

    this.chatmsgView = new BrowserView({
      webPreferences: {
        contextIsolation: true,
        sandbox: true,
        nodeIntegration: false,
      },
    });

    this.win.addBrowserView(this.chatmsgView);
    this.chatmsgView.webContents.loadURL(targetUrl);
    this.layoutBrowserView();
  }

  /** Position BrowserView below titlebar and above statusbar. */
  private layoutBrowserView(): void {
    if (!this.win || !this.chatmsgView) return;

    const { width, height } = this.win.getContentBounds();
    const viewHeight = height - TITLEBAR_HEIGHT - STATUSBAR_HEIGHT;

    if (viewHeight <= 0) return;

    this.chatmsgView.setBounds({
      x: 0,
      y: TITLEBAR_HEIGHT,
      width,
      height: viewHeight,
    });
  }

  /** Show and focus the window. */
  show(): void {
    if (!this.win) return;
    if (this.win.isMinimized()) this.win.restore();
    this.win.show();
    this.win.focus();
  }

  /** Hide the window (e.g. minimize to tray). */
  hide(): void {
    if (!this.win) return;
    this.win.hide();
  }

  /** Get the raw BrowserWindow instance. */
  getWin(): BrowserWindow | null {
    return this.win;
  }

  /** Get the chatmsg BrowserView's webContents (for NotificationBridge etc.). */
  getChatmsgWebContents(): Electron.WebContents | null {
    return this.chatmsgView?.webContents ?? null;
  }

  /** Temporarily remove BrowserView so overlay UI (e.g. SettingsPanel) is visible. */
  hideChatmsgView(): void {
    if (this.chatmsgView && this.win) {
      this.win.removeBrowserView(this.chatmsgView);
    }
  }

  /** Restore BrowserView after overlay UI is closed. */
  showChatmsgView(): void {
    if (this.chatmsgView && this.win) {
      this.win.addBrowserView(this.chatmsgView);
      this.layoutBrowserView();
    }
  }

  /** Destroy the window and chatmsg view (called on app quit). */
  destroy(): void {
    if (this.chatmsgView && this.win) {
      this.win.removeBrowserView(this.chatmsgView);
      this.chatmsgView.webContents.close();
      this.chatmsgView = null;
    }
    if (this.win) {
      this.win.destroy();
      this.win = null;
    }
  }
}

// ── Singleton export ──────────────────────────────────────────────────────

export const mainWindow = new MainWindow();
