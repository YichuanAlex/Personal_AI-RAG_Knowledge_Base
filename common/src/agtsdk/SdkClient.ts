export * from "./gen/types.gen.js"

import { createClient } from "./gen/client/client.gen.js"
import { type Config } from "./gen/client/types.gen.js"
import { AgentrtClient } from "./gen/sdk.gen.js"
import { LenientJson } from "./LenientJson.js"

export { type Config as AgentrtClientConfig, AgentrtClient }

/**
 * agentrt HTTP 客户端工厂（OpenAPI 生成 Client 之上的薄封装）
 *
 * 负责默认 fetch、目录头编码、以及 JSON 响应容错。
 */
export class SdkClient {
  /**
   * 创建带默认配置与 JSON 容错 fetch 的 {@link AgentrtClient} 实例
   *
   * @param config - OpenAPI Client 配置，可额外指定 `directory` 以设置 `x-agentrt-directory`
   * @returns 包装后的 SDK 客户端实例
   */
  static create(config?: Config & { directory?: string }): AgentrtClient {
    let fetchImpl: typeof fetch = config?.fetch ?? fetch
    if (!config?.fetch) {
      const customFetch: any = (req: any) => {
        req.timeout = false
        return fetch(req)
      }
      fetchImpl = customFetch
    }
    fetchImpl = LenientJson.wrapFetch(fetchImpl)

    config = {
      ...(config ?? {}),
      fetch: fetchImpl,
    }

    if (config?.directory) {
      const isNonASCII = /[^\x00-\x7F]/.test(config.directory)
      const encodedDirectory = isNonASCII ? encodeURIComponent(config.directory) : config.directory
      config.headers = {
        ...config.headers,
        "x-agentrt-directory": encodedDirectory,
      }
    }

    const client = createClient(config)
    return new AgentrtClient({ client })
  }
}

/**
 * 创建 agentrt HTTP 客户端（与 {@link SdkClient.create} 等价，供既有 `agt-util/sdk/client` 引用保持兼容）
 */
export function createAgentrtClient(config?: Config & { directory?: string }): AgentrtClient {
  return SdkClient.create(config)
}
