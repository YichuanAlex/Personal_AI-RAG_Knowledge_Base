export * from "./SdkClient.js"
export * from "./SdkServer.js"
export * from "./LenientJson.js"

import { SdkClient } from "./SdkClient.js"
import { SdkServer, type ServerOptions } from "./SdkServer.js"

/**
 * 一键启动本地 serve 子进程并创建指向其 URL 的 HTTP 客户端（测试/脚本用）
 */
export class AgtSDK {
  /**
   * 启动子进程服务并创建 {@link SdkClient}
   *
   * @param options - 传给子进程 `serve` 的选项（hostname/port 等）
   * @returns `client` 与可 `close()` 的 `server` 句柄
   */
  static async create(options?: ServerOptions): Promise<{
    client: ReturnType<typeof SdkClient.create>
    server: Awaited<ReturnType<typeof SdkServer.start>>
  }> {
    const server = await SdkServer.start({
      ...options,
    })

    const client = SdkClient.create({
      baseUrl: server.url,
    })

    return {
      client,
      server,
    }
  }
}

/** 与 {@link AgtSDK.create} 等价 */
export async function createAgentrt(options?: ServerOptions) {
  return AgtSDK.create(options)
}
