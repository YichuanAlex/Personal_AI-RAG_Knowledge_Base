import { spawn } from "node:child_process"
import { type Config } from "./gen/types.gen.js"

export type ServerOptions = {
  hostname?: string
  port?: number
  signal?: AbortSignal
  timeout?: number
  config?: Config
}

export type TuiOptions = {
  project?: string
  model?: string
  session?: string
  agent?: string
  signal?: AbortSignal
  config?: Config
}

export type SdkServerHandle = {
  url: string
  close: () => void
}

export type SdkTuiHandle = {
  close: () => void
}

/**
 * 通过子进程启动 `agentrt` CLI（serve / TUI），用于测试与本地集成
 */
export class SdkServer {
  /**
   * 启动 `agentrt serve` 子进程并等待监听 URL 出现在 stdout
   */
  static async start(options?: ServerOptions): Promise<SdkServerHandle> {
    const opts = Object.assign(
      {
        hostname: "127.0.0.1",
        port: 4096,
        timeout: 5000,
      },
      options ?? {},
    )

    const args = [`serve`, `--hostname=${opts.hostname}`, `--port=${opts.port}`]
    if (opts.config?.logLevel) args.push(`--log-level=${opts.config.logLevel}`)

    const proc = spawn(`agentrt`, args, {
      signal: opts.signal,
      env: {
        ...process.env,
        AGENTRT_CONFIG_CONTENT: JSON.stringify(opts?.config ?? {}),
      },
    })

    const url = await new Promise<string>((resolve, reject) => {
      const id = setTimeout(() => {
        reject(new Error(`Timeout waiting for server to start after ${opts.timeout}ms`))
      }, opts.timeout)
      let output = ""
      proc.stdout?.on("data", (chunk) => {
        output += chunk.toString()
        const lines = output.split("\n")
        for (const line of lines) {
          if (line.startsWith("agentrt server listening")) {
            const match = line.match(/on\s+(https?:\/\/[^\s]+)/)
            if (!match) {
              throw new Error(`Failed to parse server url from output: ${line}`)
            }
            clearTimeout(id)
            resolve(match[1]!)
            return
          }
        }
      })
      proc.stderr?.on("data", (chunk) => {
        output += chunk.toString()
      })
      proc.on("exit", (code) => {
        clearTimeout(id)
        let msg = `Server exited with code ${code}`
        if (output.trim()) {
          msg += `\nServer output: ${output}`
        }
        reject(new Error(msg))
      })
      proc.on("error", (error) => {
        clearTimeout(id)
        reject(error)
      })
      if (opts.signal) {
        opts.signal.addEventListener("abort", () => {
          clearTimeout(id)
          reject(new Error("Aborted"))
        })
      }
    })

    return {
      url,
      close() {
        proc.kill()
      },
    }
  }

  /**
   * 启动 `agentrt` TUI 子进程（stdio inherit）
   */
  static openTui(options?: TuiOptions): SdkTuiHandle {
    const args = []

    if (options?.project) {
      args.push(`--project=${options.project}`)
    }
    if (options?.model) {
      args.push(`--model=${options.model}`)
    }
    if (options?.session) {
      args.push(`--session=${options.session}`)
    }
    if (options?.agent) {
      args.push(`--agent=${options.agent}`)
    }

    const proc = spawn(`agentrt`, args, {
      signal: options?.signal,
      stdio: "inherit",
      env: {
        ...process.env,
        AGENTRT_CONFIG_CONTENT: JSON.stringify(options?.config ?? {}),
      },
    })

    return {
      close() {
        proc.kill()
      },
    }
  }
}

/** 与 {@link SdkServer.start} 等价 */
export async function createAgentrtServer(options?: ServerOptions): Promise<SdkServerHandle> {
  return SdkServer.start(options)
}

/** 与 {@link SdkServer.openTui} 等价 */
export function createAgentrtTui(options?: TuiOptions): SdkTuiHandle {
  return SdkServer.openTui(options)
}
