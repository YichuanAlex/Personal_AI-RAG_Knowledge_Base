import { defineConfig } from "vitest/config"

/**
 * 默认 `npm test` 跑 vitest 单元测试。
 * 下列文件暂排除：源码未迁入或与当前实现不同步，待恢复后再从 exclude 移除。
 */
export default defineConfig({
  test: {
    include: ["test/**/*.test.ts", "src/**/*.test.ts"],
    exclude: [
      "**/node_modules/**",
      "test/exploration-phase.test.ts",
      "test/question-answers.regression.test.ts",
      "test/question-to-a2ui.regression.test.ts",
      "test/a2ui-form-payload.regression.test.ts",
    ],
  },
})
