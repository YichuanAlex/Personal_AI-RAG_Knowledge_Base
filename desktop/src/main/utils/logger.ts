import log from 'electron-log';

// ── Configuration ────────────────────────────────────────────────────────────

log.transports.file.level = 'info';
log.transports.file.format = '{y}-{m}-{d} {h}:{i}:{s} [{level}] {text}';
log.transports.file.maxSize = 5 * 1024 * 1024; // 5 MB

// ── Public API ──────────────────────────────────────────────────────────────

/**
 * Create a scoped logger that prefixes all messages with [name].
 * electron-log v5: log.create({ logId: name })
 */
export function scope(name: string) {
  return log.create({ logId: name });
}

/**
 * Base logger object — exposes info, warn, error, debug.
 * Use this for unscoped logging or import a scoped logger instead.
 */
export const logger = {
  info: log.info,
  warn: log.warn,
  error: log.error,
  debug: log.debug,
};

// ── Pre-created scoped loggers ──────────────────────────────────────────────

export const backendLogger = scope('BackendProcess');
export const updateLogger = scope('UpdateManager');
export const trayLogger = scope('TrayManager');
export const notifyLogger = scope('NotificationBridge');
