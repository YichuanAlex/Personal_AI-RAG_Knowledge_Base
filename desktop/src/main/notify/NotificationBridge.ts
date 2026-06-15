import { Notification } from 'electron';
import { mainWindow } from '../window/MainWindow';
import { NotifyOptions } from '../ipc/channels';

// ── NotificationBridge ──────────────────────────────────────────────────────

const NOTIFY_PREFIX = 'notify:';
const DEV_MONITOR_DELAY = 3000; // ms — wait for BrowserView to load in dev mode

/**
 * Monitors BrowserView console output for 'notify:' prefixed messages
 * and converts them to system desktop notifications. Also supports direct
 * IPC `notify:send` from renderer.
 */
export class NotificationBridge {
  private monitoring = false;
  private consoleHandler: ((event: Electron.Event, level: number, message: string, sourceId: string, lineNumber: number) => void) | null = null;

  /** Start monitoring BrowserView console messages for 'notify:' prefix. */
  startMonitoring(): void {
    if (this.monitoring) return;

    const webContents = mainWindow.getChatmsgWebContents();
    if (!webContents) {
      console.warn('[NotificationBridge] No chatmsg webContents available — cannot monitor');
      return;
    }

    this.consoleHandler = (_event, _level, message, _sourceId, _lineNumber) => {
      this.handleConsoleMessage(message);
    };

    // 'console-message' is a valid webContents event but not in the strict
    // TS overload set — cast to string to satisfy the type checker.
    (webContents as any).on('console-message', this.consoleHandler);
    this.monitoring = true;
    console.log('[NotificationBridge] Monitoring started');
  }

  /** Start monitoring with a delay (useful in dev mode where BrowserView loads later). */
  startMonitoringDelayed(delayMs: number = DEV_MONITOR_DELAY): void {
    if (this.monitoring) return;
    setTimeout(() => this.startMonitoring(), delayMs);
  }

  /** Stop monitoring BrowserView console messages. */
  stopMonitoring(): void {
    if (!this.monitoring || !this.consoleHandler) return;

    const webContents = mainWindow.getChatmsgWebContents();
    if (webContents) {
      (webContents as any).removeListener('console-message', this.consoleHandler);
    }

    this.consoleHandler = null;
    this.monitoring = false;
    console.log('[NotificationBridge] Monitoring stopped');
  }

  /** Parse a console message; if it starts with 'notify:', extract JSON and send notification. */
  private handleConsoleMessage(message: string): void {
    if (!message.startsWith(NOTIFY_PREFIX)) return;

    const jsonStr = message.slice(NOTIFY_PREFIX.length).trim();
    try {
      const opts: NotifyOptions = JSON.parse(jsonStr);
      this.sendNotification(opts);
    } catch (err) {
      console.warn('[NotificationBridge] Failed to parse notify payload:', jsonStr, err);
    }
  }

  /**
   * Send a system desktop notification.
   * On click, restores the window from hidden/tray state.
   * Only sends if Notification.isSupported().
   */
  sendNotification(opts: NotifyOptions): void {
    if (!Notification.isSupported()) {
      console.warn('[NotificationBridge] System notifications not supported on this platform');
      return;
    }

    const notification = new Notification({
      title: opts.title,
      body: opts.body,
      icon: opts.icon,
      urgency: opts.urgency,
    });

    notification.on('click', () => {
      mainWindow.show();
    });

    notification.show();
  }
}

// ── Singleton export ────────────────────────────────────────────────────────

export const notificationBridge = new NotificationBridge();
