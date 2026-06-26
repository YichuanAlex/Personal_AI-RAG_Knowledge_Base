import Store from 'electron-store';
import { BackendMode } from '../ipc/channels';
import { PATHS } from '../utils/paths';

// ── Store schema ──────────────────────────────────────────────────────────────

interface BackendConfigSchema {
  mode: BackendMode;
  remoteUrl: string;
  localPort: number;
  dgspacePath: string;
}

const defaults: BackendConfigSchema = {
  mode: 'local',
  remoteUrl: '',
  localPort: 5700,
  dgspacePath: '',
};

// ── BackendConfig class ───────────────────────────────────────────────────────

export class BackendConfig {
  private store: Store<BackendConfigSchema>;

  constructor() {
    this.store = new Store<BackendConfigSchema>({
      defaults,
      name: 'backend-config',
    });
  }

  getMode(): BackendMode {
    return this.store.get('mode');
  }

  setMode(mode: BackendMode): void {
    this.store.set('mode', mode);
  }

  getRemoteUrl(): string {
    return this.store.get('remoteUrl');
  }

  setRemoteUrl(url: string): void {
    this.store.set('remoteUrl', url);
  }

  getLocalPort(): number {
    return this.store.get('localPort');
  }

  getDgspacePath(): string {
    return this.store.get('dgspacePath');
  }

  setDgspacePath(path: string): void {
    this.store.set('dgspacePath', path);
  }

  /**
   * Return the dgspace path to use:
   * - If user has specified a custom path, return it directly (absolute path)
   * - If dgspacePath is empty, return the default: `${PATHS.userData}/dgspace`
   */
  getDgspacePathOrDefault(): string {
    const custom = this.getDgspacePath();
    if (custom) return custom;
    return `${PATHS.userData}/dgspace`;
  }

  /**
   * Return the full URL to use for the backend:
   * - Local mode: http://localhost:<localPort>
   * - Remote mode: the configured remoteUrl
   */
  getBackendUrl(): string {
    if (this.getMode() === 'local') {
      return `http://localhost:${this.getLocalPort()}`;
    }
    return this.getRemoteUrl();
  }
}

// ── Singleton export ──────────────────────────────────────────────────────────

export const backendConfig = new BackendConfig();
