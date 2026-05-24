---
name: agentrt-verify
description: AgentRT 改代码后的重启与浏览器端到端验收。在修改 agt2java/chatmsg 运行行为、用户要求验证修复、或声称「已完成/测试通过」前使用。
---

# AgentRT 开发验收

## 何时使用

- 改了 `agentrt/agt2java/src/main/**` 或 `src/main/resources/**`
- 改了 `agentrt/chatmsg` 且影响运行
- 用户要求确认 UI/会话/工具/终端展示是否正常

纯文档/注释改动可跳过重启。

## 步骤

### 1. 重启

见 Skill **`agentrt-devctl`**，或：

```bash
cd /Users/admin/Documents/agentrt
./devctl.sh restart all
./devctl.sh status
```

### 2. Maven（补充，不能代替浏览器）

```bash
cd /Users/admin/Documents/agentrt/agentrt/agt2java
mvn -Dtest=<相关TestClass> test
```

### 3. 浏览器验收

- 打开 `http://127.0.0.1:3700`
- **新建会话**（旧会话可能缓存错误 part）
- 复现用户场景；检查文本/工具/终端/reasoning 块
- Cursor 可用 `cursor-ide-browser` MCP；Claude Code 用可用浏览器工具或请用户确认

**禁止**仅用 curl 或 mvn test 后声称「浏览器已验证通过」。

### 4. 汇报模板

```markdown
## 验证
- 重启：已执行 `./devctl.sh restart …`
- Maven：通过 / 未跑 / 失败原因
- 浏览器：通过 / 未通过 / 阻塞原因
```

## 参考

- 索引：[testcase/README.md](../../testcase/README.md)
- 全工具用例：`agt2java/docs/testcase/basic-tools-natural-language-test.md`
- 批量脚本：`agt2java/docs/testcase/scripts/run-basic-tools-batch.sh`
