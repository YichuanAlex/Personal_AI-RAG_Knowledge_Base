import http from 'http';
import fs from 'fs';
import path from 'path';
import { app } from 'electron';
import url from 'url';
import { logger } from '../utils/logger';

/**
 * Lightweight static file server that serves the chatmsg SPA
 * and proxies /agentrt/ requests to the backend.
 * This mirrors the Vite dev server behavior in production:
 *   - chatmsg files served from local resources
 *   - /agentrt/* proxied to localhost:{backendPort}
 *
 * Usage: BrowserView loads http://localhost:{staticPort}/
 */

export class StaticServer {
  private server: http.Server | null = null;
  private staticPort: number = 3700;
  private backendPort: number = 5700;
  private chatmsgDir: string = '';

  /**
   * Configure the static server.
   * @param backendPort Port where the Java backend runs
   * @param preferredPort Preferred port for the static server (default 3700)
   */
  configure(backendPort: number, preferredPort: number = 3700): void {
    this.backendPort = backendPort;
    this.staticPort = preferredPort;
  }

  /**
   * Resolve the chatmsg SPA directory.
   * In packaged app: resources/chatmsg/
   * In dev mode: not needed (Vite dev server handles it)
   */
  private resolveChatmsgDir(): string {
    // Packaged app: resources/chatmsg/
    const packaged = path.join(process.resourcesPath, 'chatmsg');
    if (fs.existsSync(path.join(packaged, 'index.html'))) {
      return packaged;
    }

    // Fallback: check userData/chatmsg/ (for dev testing)
    const userData = path.join(app.getPath('userData'), 'chatmsg');
    if (fs.existsSync(path.join(userData, 'index.html'))) {
      return userData;
    }

    return '';
  }

  /**
   * Start the static server. Returns the actual port used.
   * If preferredPort is occupied, tries incrementally up to preferredPort+100.
   */
  async start(): Promise<number> {
    this.chatmsgDir = this.resolveChatmsgDir();
    if (!this.chatmsgDir) {
      throw new Error('chatmsg SPA directory not found');
    }

    // Try preferred port, then increment
    let port = this.staticPort;
    for (let i = 0; i < 100; i++) {
      try {
        const actualPort = await this.tryStart(port);
        this.staticPort = actualPort;
        return actualPort;
      } catch {
        port++;
      }
    }
    throw new Error(`Cannot find available port in range ${this.staticPort}-${this.staticPort + 99}`);
  }

  private tryStart(port: number): Promise<number> {
    return new Promise((resolve, reject) => {
      this.server = http.createServer((req, res) => this.handleRequest(req, res));

      this.server.on('error', (err: any) => {
        if (err.code === 'EADDRINUSE') {
          reject(err);
        } else {
          console.error('[StaticServer] error:', err);
        }
      });

      this.server.listen(port, '127.0.0.1', () => {
        logger.info(`[StaticServer] Listening on http://127.0.0.1:${port}`);
        resolve(port);
      });
    });
  }

  /** Stop the static server. */
  async stop(): Promise<void> {
    if (this.server) {
      this.server.close();
      this.server = null;
    }
  }

  /** Get the URL where chatmsg can be loaded. */
  getUrl(): string {
    return `http://127.0.0.1:${this.staticPort}`;
  }

  /** Handle incoming HTTP request. */
  private handleRequest(req: http.IncomingMessage, res: http.ServerResponse): void {
    const parsedUrl = url.parse(req.url || '/', true);
    const pathname = parsedUrl.pathname || '/';

    // Proxy /agentrt/* requests to the backend
    if (pathname.startsWith('/agentrt')) {
      this.proxyToBackend(req, res);
      return;
    }

    // Serve static files from chatmsg directory
    this.serveStaticFile(pathname, res);
  }

  /** Serve a static file from the chatmsg SPA directory. */
  private serveStaticFile(pathname: string, res: http.ServerResponse): void {
    // Decode URL-encoded pathname (e.g. %E6%9C%BA%E5%99%A8%E4%BA%BA → 机器人)
    // so that assets with non-ASCII filenames can be resolved on the filesystem.
    const decodedPathname = decodeURIComponent(pathname);

    // Default to index.html for SPA routes (Vue Router hash mode)
    let filePath = path.join(this.chatmsgDir, decodedPathname === '/' ? 'index.html' : decodedPathname);

    // If file doesn't exist, serve index.html (SPA fallback)
    if (!fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
      filePath = path.join(this.chatmsgDir, 'index.html');
    }

    const ext = path.extname(filePath);
    const mimeTypes: Record<string, string> = {
      '.html': 'text/html',
      '.js':   'text/javascript',
      '.mjs':  'text/javascript',
      '.css':  'text/css',
      '.json': 'application/json',
      '.png':  'image/png',
      '.jpg':  'image/jpeg',
      '.svg':  'image/svg+xml',
      '.ico':  'image/x-icon',
      '.woff': 'font/woff',
      '.woff2':'font/woff2',
      '.ttf':  'font/ttf',
    };

    const contentType = mimeTypes[ext] || 'application/octet-stream';

    fs.readFile(filePath, (err, data) => {
      if (err) {
        res.writeHead(404);
        res.end('Not found');
        return;
      }
      res.writeHead(200, { 'Content-Type': contentType });
      res.end(data);
    });
  }

  /** Proxy /agentrt/* requests to the backend server. */
  private proxyToBackend(req: http.IncomingMessage, res: http.ServerResponse): void {
    const backendUrl = `http://127.0.0.1:${this.backendPort}${req.url}`;

    // Collect request body
    const chunks: Buffer[] = [];
    req.on('data', (chunk) => chunks.push(chunk));
    req.on('end', () => {
      const body = Buffer.concat(chunks);

      const options = {
        hostname: '127.0.0.1',
        port: this.backendPort,
        path: req.url,
        method: req.method,
        headers: { ...req.headers, host: `127.0.0.1:${this.backendPort}` },
      };

      const proxyReq = http.request(options, (proxyRes) => {
        // SSE needs special handling: don't buffer, stream directly
        const isSSE = proxyRes.headers['content-type']?.includes('text/event-stream');

        if (isSSE) {
          res.writeHead(proxyRes.statusCode || 200, proxyRes.headers);
          proxyRes.pipe(res); // Stream SSE events directly
        } else {
          // Regular response: collect and forward
          const resChunks: Buffer[] = [];
          proxyRes.on('data', (chunk) => resChunks.push(chunk));
          proxyRes.on('end', () => {
            const resBody = Buffer.concat(resChunks);
            res.writeHead(proxyRes.statusCode || 200, proxyRes.headers);
            res.end(resBody);
          });
        }
      });

      proxyReq.on('error', (err) => {
        console.error('[StaticServer] proxy error:', err.message);
        res.writeHead(502);
        res.end('Backend unavailable');
      });

      if (body.length > 0) {
        proxyReq.write(body);
      }
      proxyReq.end();
    });
  }
}
