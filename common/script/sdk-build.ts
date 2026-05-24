#!/usr/bin/env bun

/** OpenAPI 生成 src/agtsdk/gen + 格式化；本包 exports 指向源码，不再打 dist/sdk。 */
const dir = new URL("..", import.meta.url).pathname
process.chdir(dir)

import { $ } from "bun"
import path from "node:path"
import { writeFileSync } from "node:fs"

import { createClient } from "@hey-api/openapi-ts"

const baseUrl = process.env.AGT_BASE_URL ?? "http://localhost:5700"
const resp = await fetch(`${baseUrl}/agentrt/openapi.json`)
if (!resp.ok) throw new Error(`获取 openapi.json 失败: ${resp.status} ${resp.statusText}`)
writeFileSync("./openapi.json", await resp.text())

await createClient({
  input: "./openapi.json",
  output: {
    path: "./src/agtsdk/gen",
    tsConfigPath: path.join(dir, "tsconfig.sdk.json"),
    clean: true,
  },
  plugins: [
    {
      name: "@hey-api/typescript",
      exportFromIndex: false,
    },
    {
      name: "@hey-api/sdk",
      operations: {
        strategy: "single",
        containerName: "AgentrtClient",
        methods: "instance",
      },
      exportFromIndex: false,
      auth: false,
      paramsStructure: "flat",
    },
    {
      name: "@hey-api/client-fetch",
      exportFromIndex: false,
      baseUrl: "http://localhost:5700",
    },
  ],
})

await $`bun prettier --write src/agtsdk/gen src/agtsdk/SdkClient.ts src/agtsdk/SdkServer.ts src/agtsdk/LenientJson.ts src/agtsdk/AgtSDK.ts src/agtsdk/SdkExample.ts`
await $`rm openapi.json`
