import { createAgentrtClient } from "./SdkClient.js"
import { SdkServer } from "./SdkServer.js"

/**
 * 批量对 `packages/core/*.ts` 发起会话提示的示例脚本（需本地可执行 `agentrt`）
 */
export class SdkExample {
  static async run(): Promise<void> {
    const server = await SdkServer.start()
    const client = createAgentrtClient({ baseUrl: server.url })

    const files = await Array.fromAsync(new Bun.Glob("packages/core/*.ts").scan())

    await Promise.all(
      files.map(async (file) => {
        console.log("processing", file)
        const created = await client.session.create()
        const sessionID = created.data?.id
        if (!sessionID) throw new Error("session.create() did not return id")

        await client.session.prompt({
          sessionID,
          parts: [
            {
              type: "file",
              mime: "text/plain",
              url: `file://${file}`,
            },
            {
              type: "text",
              text: `Write tests for every public function in this file.`,
            },
          ],
        })
        console.log("done", file)
      }),
    )
  }
}

await SdkExample.run()
