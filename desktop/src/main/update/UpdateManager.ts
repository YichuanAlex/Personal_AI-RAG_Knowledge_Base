import { autoUpdater, UpdateCheckResult as ElectronUpdateCheckResult } from 'electron-updater';
import { mainWindow } from '../window/MainWindow';
import { updateLogger } from '../utils/logger';
import { UpdateCheckResult } from '../ipc/channels';

// ── Update progress state ──────────────────────────────────────────────────

interface DownloadProgress {
  percent: number;
  transferred: number;
  total: number;
  bytesPerSecond: number;
}

// ── Force update state ─────────────────────────────────────────────────────

let forceUpdateCountdownTimer: ReturnType<typeof setInterval> | null = null;
let forceUpdateCountdownSeconds = 0;

// ── Current download progress ──────────────────────────────────────────────

let currentProgress: DownloadProgress | null = null;

// ── Periodic check interval ────────────────────────────────────────────────

let periodicCheckInterval: ReturnType<typeof setInterval> | null = null;

// ── Helper: push event to renderer ─────────────────────────────────────────

function pushEvent(channel: string, payload: any): void {
  const win = mainWindow.getWin();
  if (win && !win.isDestroyed()) {
    win.webContents.send(channel, payload);
  }
}

// ── UpdateManager class ────────────────────────────────────────────────────

export class UpdateManager {
  private feedUrl: string;

  constructor(feedUrl?: string) {
    // Default placeholder URL — configurable via constructor or later
    this.feedUrl = feedUrl ?? 'http://localhost:2493/';

    // Configure autoUpdater
    autoUpdater.autoDownload = false;
    autoUpdater.autoInstallOnAppQuit = false;
    autoUpdater.setFeedURL(this.feedUrl);

    // Wire up autoUpdater events
    autoUpdater.on('update-available', (info) => {
      updateLogger.info('Update available:', info.version);

      // Push update:available event to renderer
      pushEvent('update:available', {
        version: info.version,
        releaseDate: info.releaseDate ?? '',
      });

      // Check for force update flag in release notes metadata
      const isForce = this.parseForceUpdate(info);
      if (isForce) {
        updateLogger.info('Force update detected, auto-downloading');
        this.download();
      }
    });

    autoUpdater.on('update-not-available', (info) => {
      updateLogger.info('No update available (current:', info.version, ')');
    });

    autoUpdater.on('download-progress', (progressInfo) => {
      currentProgress = {
        percent: progressInfo.percent,
        transferred: progressInfo.transferred,
        total: progressInfo.total,
        bytesPerSecond: progressInfo.bytesPerSecond,
      };

      pushEvent('update:progress', {
        percent: progressInfo.percent,
        transferred: progressInfo.transferred,
        total: progressInfo.total,
      });
    });

    autoUpdater.on('update-downloaded', (event) => {
      updateLogger.info('Update downloaded:', event.version);

      currentProgress = null;

      pushEvent('update:downloaded', {
        version: event.version,
      });
    });

    autoUpdater.on('error', (error) => {
      updateLogger.error('Update error:', error.message);

      pushEvent('update:error', {
        message: error.message,
      });
    });
  }

  // ── Periodic check ────────────────────────────────────────────────────────

  /**
   * Start periodic update checks.
   * Checks once immediately, then every intervalMs (default: 1 hour).
   */
  startPeriodicCheck(intervalMs = 3600000): void {
    // Check once at startup
    this.check().catch((err) => {
      updateLogger.warn('Initial check failed:', err.message);
    });

    // Then check periodically
    if (periodicCheckInterval) {
      clearInterval(periodicCheckInterval);
    }

    periodicCheckInterval = setInterval(() => {
      this.check().catch((err) => {
        updateLogger.warn('Periodic check failed:', err.message);
      });
    }, intervalMs);

    updateLogger.info('Periodic check started (interval:', intervalMs, 'ms)');
  }

  /**
   * Stop periodic update checks.
   */
  stopPeriodicCheck(): void {
    if (periodicCheckInterval) {
      clearInterval(periodicCheckInterval);
      periodicCheckInterval = null;
      updateLogger.info('Periodic check stopped');
    }
  }

  // ── Check for updates ──────────────────────────────────────────────────────

  /**
   * Check for updates. Returns a simplified UpdateCheckResult.
   * If an update is available, 'update:available' is pushed to the renderer.
   */
  async check(): Promise<UpdateCheckResult> {
    try {
      const result: ElectronUpdateCheckResult | null = await autoUpdater.checkForUpdates();

      if (!result) {
        return { available: false };
      }

      return {
        available: result.isUpdateAvailable,
        version: result.updateInfo.version,
        releaseDate: result.updateInfo.releaseDate ?? undefined,
      };
    } catch (err: any) {
      updateLogger.error('check() error:', err.message);
      pushEvent('update:error', { message: err.message });
      return { available: false };
    }
  }

  // ── Download update ────────────────────────────────────────────────────────

  /**
   * Download the available update.
   * Progress events are pushed to renderer via 'update:progress'.
   * When download completes, 'update:downloaded' is pushed.
   */
  async download(): Promise<void> {
    try {
      await autoUpdater.downloadUpdate();
      updateLogger.info('Download initiated');
    } catch (err: any) {
      updateLogger.error('download() error:', err.message);
      pushEvent('update:error', { message: err.message });
    }
  }

  // ── Install update ──────────────────────────────────────────────────────────

  /**
   * Quit the app and install the downloaded update.
   * Should only be called after 'update-downloaded' event.
   */
  install(): void {
    updateLogger.info('Installing update (quitAndInstall)');
    autoUpdater.quitAndInstall();
  }

  // ── Get current download progress ────────────────────────────────────────

  /**
   * Return current download progress, or null if not downloading.
   */
  getProgress(): { percent: number } | null {
    if (!currentProgress) return null;
    return { percent: currentProgress.percent };
  }

  // ── Force update ──────────────────────────────────────────────────────────

  /**
   * Check if the update info contains a forceUpdate flag.
   * The forceUpdate flag can be embedded in releaseNotes as a JSON string,
   * or in the releaseName field.
   */
  parseForceUpdate(info: any): boolean {
    try {
      // Check releaseNotes for forceUpdate flag
      // releaseNotes can be a string (JSON) or an array of objects
      const notes = info.releaseNotes;

      if (typeof notes === 'string') {
        try {
          const parsed = JSON.parse(notes);
          if (parsed && parsed.forceUpdate === true) return true;
        } catch {
          // Not JSON — check if the string contains forceUpdate keyword
          if (notes.includes('forceUpdate')) return true;
        }
      } else if (Array.isArray(notes)) {
        // releaseNotes as array of { version, note } objects
        for (const entry of notes) {
          const noteText = typeof entry.note === 'string' ? entry.note : '';
          try {
            const parsed = JSON.parse(noteText);
            if (parsed && parsed.forceUpdate === true) return true;
          } catch {
            // Not JSON — skip
          }
        }
      }

      // Check releaseName for forceUpdate
      if (info.releaseName && typeof info.releaseName === 'string') {
        try {
          const parsed = JSON.parse(info.releaseName);
          if (parsed && parsed.forceUpdate === true) return true;
        } catch {
          // Not JSON — skip
        }
      }

      return false;
    } catch {
      return false;
    }
  }

  /**
   * Start a countdown timer. When the countdown reaches 0, auto-install.
   * Sends countdown progress to renderer via 'update:progress' with percent
   * representing remaining time as a countdown.
   */
  startForceUpdateCountdown(seconds: number): void {
    // Clear any existing countdown
    if (forceUpdateCountdownTimer) {
      clearInterval(forceUpdateCountdownTimer);
    }

    forceUpdateCountdownSeconds = seconds;
    updateLogger.info('Force update countdown started:', seconds, 'seconds');

    forceUpdateCountdownTimer = setInterval(() => {
      forceUpdateCountdownSeconds--;

      // Push countdown progress as percent (0-100 where 100 = just started)
      const percent = Math.round((forceUpdateCountdownSeconds / seconds) * 100);
      pushEvent('update:progress', {
        percent,
        transferred: forceUpdateCountdownSeconds,
        total: seconds,
      });

      if (forceUpdateCountdownSeconds <= 0) {
        clearInterval(forceUpdateCountdownTimer!);
        forceUpdateCountdownTimer = null;
        updateLogger.info('Force update countdown complete, installing');
        this.install();
      }
    }, 1000);
  }

  /**
   * Cancel the force update countdown.
   */
  cancelForceUpdateCountdown(): void {
    if (forceUpdateCountdownTimer) {
      clearInterval(forceUpdateCountdownTimer);
      forceUpdateCountdownTimer = null;
      forceUpdateCountdownSeconds = 0;
      updateLogger.info('Force update countdown cancelled');
    }
  }

  // ── Feed URL configuration ────────────────────────────────────────────────

  /**
   * Change the update feed URL. Useful for switching between staging/production.
   */
  setFeedUrl(url: string): void {
    this.feedUrl = url;
    autoUpdater.setFeedURL(url);
    updateLogger.info('Feed URL updated:', url);
  }

  /**
   * Get the current feed URL.
   */
  getFeedUrl(): string {
    return this.feedUrl;
  }
}

// ── Singleton export ────────────────────────────────────────────────────────

export const updateManager = new UpdateManager();
