import { EventEmitter } from 'events';
import { spawn, ChildProcess } from 'child_process';
import http from 'http';
import { ensureBackendJar, resolveJavaBinary } from '../utils/paths';
import { PATHS } from '../utils/paths';
import { backendLogger } from '../utils/logger';
import { backendConfig } from './BackendConfig';
import { BackendMode, BackendStatus } from '../ipc/channels';

// ── Types ──────────────────────────────────────────────────────────────────────

type ProcessState = 'stopped' | 'starting' | 'running' | 'error';

/**
 * The backend health endpoint can return two formats:
 * 1. Wrapped: {"code": 0, "data": {"status": "UP", ...}}  (older format)
 * 2. Direct: {"status": "UP", "version": "...", "uptime": ...}  (current format)
 */
interface HealthResponseWrapped {
  code: number;
  data: { status: string };
}

interface HealthResponseDirect {
  status: string;
  version?: string;
  uptime?: number;
}

// ── BackendProcess class ────────────────────────────────────────────────────────

export class BackendProcess extends EventEmitter {
  private child: ChildProcess | null = null;
  private healthCheckTimer: ReturnType<typeof setInterval> | null = null;
  private healthy = false;
  private state: ProcessState = 'stopped';
  private port: number;
  /** Flag set by restartForConfig handler; consumed by healthy listener in main.ts */
  public needsChatmsgReload = false;

  constructor() {
    super();
    this.port = backendConfig.getLocalPort();
  }

  // ── Start ──────────────────────────────────────────────────────────────────

  /**
   * Spawn the Java backend process.
   * Returns true if spawned successfully, false if JAR not found.
   */
  start(): boolean {
    if (this.child) {
      backendLogger.warn('Already running, skipping start');
      return true;
    }

    const jarPath = ensureBackendJar();
    if (!jarPath) {
      backendLogger.error('JAR not found — cannot start backend');
      this.state = 'error';
      this.emit('error', 'JAR not found');
      return false;
    }

    this.state = 'starting';
    this.emit('state', this.state);

    // Use bundled JRE if available, fall back to system java
    const javaBin = resolveJavaBinary();
    backendLogger.info('Using Java binary:', javaBin);

    this.child = spawn(javaBin, [
      '-jar', jarPath,
      `--server.port=${this.port}`,
    ], {
      stdio: ['ignore', 'pipe', 'pipe'],
      detached: false,
      env: {
        ...process.env,
        // agt2java RunDirResolver uses AGENTRT_RUN_ROOT to resolve the log directory.
        // In packaged macOS apps, user.dir resolves to "/" (root), making the default
        // ".run/logs" path resolve to "/.run/logs" which is not writable.
        // Point it to userData so logs go to ~/Library/Application Support/agentrt-desktop/.
        AGENTRT_RUN_ROOT: PATHS.userData,
        // agt2java DgSpacePathResolver uses AGENTRT_DGSPACE_REPO_ROOT to resolve
        // the dgspace repo directory. If not set, defaults to ./dgspace relative to
        // AGENTRT_RUN_ROOT. Setting this explicitly ensures the user's chosen path
        // (or the default userData/dgspace) is used consistently.
        AGENTRT_DGSPACE_REPO_ROOT: backendConfig.getDgspacePathOrDefault(),
      },
    });

    backendLogger.info('Spawned java process, PID:', this.child.pid);

    // Log stdout
    this.child.stdout?.on('data', (data: Buffer) => {
      const lines = data.toString().trim().split('\n');
      for (const line of lines) {
        backendLogger.info('[stdout]', line);
      }
    });

    // Log stderr
    this.child.stderr?.on('data', (data: Buffer) => {
      const lines = data.toString().trim().split('\n');
      for (const line of lines) {
        backendLogger.info('[stderr]', line);
      }
    });

    // Handle exit
    this.child.on('exit', (code, signal) => {
      backendLogger.info('Exited with code=', code, 'signal=', signal);
      this.child = null;
      this.stopHealthCheck();
      this.healthy = false;
      this.state = code === 0 ? 'stopped' : 'error';
      this.emit('state', this.state);
      this.emit('exited', code, signal);
    });

    // Handle spawn error
    this.child.on('error', (err) => {
      backendLogger.error('Spawn error:', err);
      this.child = null;
      this.state = 'error';
      this.emit('error', err.message);
      this.emit('state', this.state);
    });

    // Start health check polling
    this.startHealthCheck();

    // Mark as started (spawned successfully)
    this.emit('started');

    return true;
  }

  // ── Stop ───────────────────────────────────────────────────────────────────

  /**
   * Stop the backend process. Sends SIGTERM, waits up to 30s,
   * then SIGKILL if still alive.
   * Returns true if stopped successfully.
   */
  async stop(): Promise<boolean> {
    if (!this.child) {
      this.stopHealthCheck();
      this.healthy = false;
      this.state = 'stopped';
      return true;
    }

    this.stopHealthCheck();
    this.healthy = false;

    const pid = this.child.pid;

    // Send SIGTERM
    try {
      this.child.kill('SIGTERM');
    } catch (err) {
      backendLogger.error('SIGTERM error:', err);
    }

    // Wait up to 30 seconds for exit
    const exited = await this.waitForExit(pid, 30000);

    if (!exited && this.child) {
      backendLogger.warn('Process did not exit after 30s, sending SIGKILL');
      try {
        this.child.kill('SIGKILL');
      } catch (err) {
        backendLogger.error('SIGKILL error:', err);
      }
      // Wait a bit more after SIGKILL
      await this.waitForExit(pid, 5000);
    }

    this.child = null;
    this.state = 'stopped';
    this.emit('state', this.state);
    return true;
  }

  // ── Health check ───────────────────────────────────────────────────────────

  private startHealthCheck(): void {
    if (this.healthCheckTimer) return;

    this.healthCheckTimer = setInterval(() => {
      this.pollHealth();
    }, 2000);
  }

  private stopHealthCheck(): void {
    if (this.healthCheckTimer) {
      clearInterval(this.healthCheckTimer);
      this.healthCheckTimer = null;
    }
  }

  /** Parse backend health response — supports both formats. */
  private isUp(body: any): boolean {
    // Direct format: {"status": "UP", ...}
    if (body.status === 'UP') return true;
    // Wrapped format: {"code": 0, "data": {"status": "UP"}}
    if (body.code === 0 && body.data?.status === 'UP') return true;
    return false;
  }

  private pollHealth(): void {
    const url = `http://localhost:${this.port}/agentrt/health`;
    this.httpGet(url)
      .then((res) => {
        const body = JSON.parse(res);
        if (this.isUp(body)) {
          if (!this.healthy) {
            this.healthy = true;
            this.state = 'running';
            this.emit('healthy');
            this.emit('state', this.state);
          }
        } else {
          if (this.healthy) {
            this.healthy = false;
            this.emit('unhealthy');
          }
        }
      })
      .catch(() => {
        if (this.healthy) {
          this.healthy = false;
          this.emit('unhealthy');
        }
      });
  }

  // ── Remote URL validation ──────────────────────────────────────────────────

  /**
   * Check if a remote backend URL is reachable via the health endpoint.
   * Returns true if the backend responds with status "UP".
   */
  async checkRemote(url: string): Promise<boolean> {
    // Normalize URL: strip trailing slash
    const baseUrl = url.replace(/\/+$/, '');
    const healthUrl = `${baseUrl}/agentrt/health`;
    try {
      const res = await this.httpGet(healthUrl);
      return this.isUp(JSON.parse(res));
    } catch {
      return false;
    }
  }

  /**
   * Start health polling for an externally-running backend (dev mode).
   * This is used when no JAR was found locally but the user has an
   * external backend running at the configured URL.
   */
  startExternalHealthCheck(): void {
    if (this.healthCheckTimer) return; // Already polling

    backendLogger.info('Starting external health polling for dev mode');
    this.state = 'starting';
    this.emit('state', this.state);

    this.healthCheckTimer = setInterval(() => {
      const url = `http://localhost:${this.port}/agentrt/health`;
      this.httpGet(url)
        .then((res) => {
          const body = JSON.parse(res);
          if (this.isUp(body)) {
            if (!this.healthy) {
              this.healthy = true;
              this.state = 'running';
              this.emit('healthy');
              this.emit('state', this.state);
            }
          } else {
            if (this.healthy) {
              this.healthy = false;
              this.state = 'error';
              this.emit('unhealthy');
              this.emit('state', this.state);
            }
          }
        })
        .catch(() => {
          if (this.healthy) {
            this.healthy = false;
            this.state = 'error';
            this.emit('unhealthy');
            this.emit('state', this.state);
          }
        });
    }, 2000);
  }

  // ── Public getters ──────────────────────────────────────────────────────────

  isHealthy(): boolean {
    return this.healthy;
  }

  getState(): ProcessState {
    return this.state;
  }

  getStatus(): BackendStatus {
    return {
      mode: backendConfig.getMode(),
      url: backendConfig.getBackendUrl(),
      healthy: this.healthy,
      state: this.state,
    };
  }

  // ── Internal helpers ────────────────────────────────────────────────────────

  /**
   * Wait for a child process to exit, up to `timeoutMs` milliseconds.
   * Returns true if the process exited within the timeout.
   */
  private waitForExit(pid: number | undefined, timeoutMs: number): Promise<boolean> {
    if (!pid) return Promise.resolve(true);

    return new Promise((resolve) => {
      const deadline = Date.now() + timeoutMs;

      const check = () => {
        // Process already gone
        if (!this.child) {
          resolve(true);
          return;
        }

        if (Date.now() >= deadline) {
          resolve(false);
          return;
        }

        // Check if process is still alive
        try {
          // Sending signal 0 checks if process exists without actually sending a signal
          process.kill(pid, 0);
          // Still alive, wait a bit
          setTimeout(check, 500);
        } catch {
          // Process no longer exists
          resolve(true);
        }
      };

      setTimeout(check, 500);
    });
  }

  /** Simple HTTP GET using Node.js http module. No external dependencies. */
  private httpGet(url: string): Promise<string> {
    return new Promise((resolve, reject) => {
      const parsed = new URL(url);

      const options = {
        hostname: parsed.hostname,
        port: parsed.port || (parsed.protocol === 'https:' ? 443 : 80),
        path: parsed.pathname + parsed.search,
        method: 'GET',
        timeout: 5000,
      };

      const req = http.request(options, (res) => {
        let data = '';
        res.on('data', (chunk: Buffer) => {
          data += chunk.toString();
        });
        res.on('end', () => {
          const statusCode = res.statusCode ?? 0;
          if (statusCode >= 200 && statusCode < 300) {
            resolve(data);
          } else {
            reject(new Error(`HTTP ${statusCode}`));
          }
        });
      });

      req.on('error', reject);
      req.on('timeout', () => {
        req.destroy();
        reject(new Error('Request timeout'));
      });

      req.end();
    });
  }
}

// ── Singleton export ──────────────────────────────────────────────────────────

export const backendProcess = new BackendProcess();
