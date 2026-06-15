import { app } from 'electron';
import fs from 'fs';
import path from 'path';

// ── App path constants ───────────────────────────────────────────────────────

export const PATHS = {
  userData: app.getPath('userData'),
  resources: process.resourcesPath,
  backendJar: path.join(app.getPath('userData'), 'backend', 'agentrt-exec.jar'),
  logs: app.getPath('userData'),
};

// ── JAR extraction utility ───────────────────────────────────────────────────

/**
 * Copy the fat JAR from process.resourcesPath/backend/ to userData/backend/
 * on first run, then use the cached copy on subsequent runs.
 * Returns the JAR path or empty string if not found.
 */
export function ensureBackendJar(): string {
  const sourceDir = path.join(process.resourcesPath, 'backend');
  const sourceJar = path.join(sourceDir, 'agentrt-exec.jar');
  const destDir = path.join(PATHS.userData, 'backend');
  const destJar = PATHS.backendJar;

  // If cached copy already exists, use it
  if (fs.existsSync(destJar)) {
    return destJar;
  }

  // Check if source JAR exists (in packaged app)
  if (!fs.existsSync(sourceJar)) {
    console.warn('[paths] Source JAR not found at', sourceJar);
    return '';
  }

  // Ensure destination directory exists
  if (!fs.existsSync(destDir)) {
    fs.mkdirSync(destDir, { recursive: true });
  }

  // Copy JAR to userData for caching
  try {
    fs.copyFileSync(sourceJar, destJar);
    console.log('[paths] JAR copied to', destJar);
    return destJar;
  } catch (err) {
    console.error('[paths] Failed to copy JAR:', err);
    return '';
  }
}
