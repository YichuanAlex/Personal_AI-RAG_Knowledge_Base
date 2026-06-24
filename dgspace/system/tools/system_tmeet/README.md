# 腾讯会议 CLI（system_tmeet）

AgentRT 对官方 [tmeet](https://github.com/TencentCloud/tencentmeeting-cli) 的薄适配层，走 **Device Code OAuth** 授权，暴露 7 个工具给 `cli_tool` / `tool_search`。

## 前置条件

1. **安装 tmeet**（macOS 示例）：

```bash
# 从 GitHub Release 下载，或按官方文档安装
# https://github.com/TencentCloud/tencentmeeting-cli/releases
```

2. **一次性授权**（在跑 AgentRT 的机器上）：

```bash
tmeet auth login
# headless：tmeet auth login --no-browser  # 复制 URL 扫码
tmeet auth status
```

3. **构建适配层**：

```bash
cd agentrt/dgspace/system/tools/system_tmeet/dev
npm install
npm run build:bundle
```

## 目录结构

```text
system_tmeet/
├── tool.yaml
├── bin/system-tmeet-cli
├── dist/cli.bundle.cjs
├── config/tmeet.example.yaml   → 复制为 tmeet.yaml（可选）
└── dev/scripts/                # 源码
```

## 自测

```bash
bin/system-tmeet-cli list --json
bin/system-tmeet-cli run auth_status --json '{}' --json-output
bin/system-tmeet-cli run list_meetings --json '{}' --json-output
```

## 暴露工具

| tool_key | 说明 |
|----------|------|
| `system_tmeet_auth_status` | 是否已登录 |
| `system_tmeet_create_meeting` | 创建会议 |
| `system_tmeet_get_meeting` | 会议详情 |
| `system_tmeet_list_meetings` | 未开始/进行中 |
| `system_tmeet_list_meetings_ended` | 已结束 |
| `system_tmeet_list_recordings` | 录制列表 |
| `system_tmeet_get_transcript` | 转写文本（MDT 诊中记录） |

## Agent 策略

在 agent 的 `tools.allow` 中放行 `system_tmeet_*`，或从 `deny` 列表移除。

## 授权说明

- 凭证由 **tmeet 本地加密存储**（`~/.tmeet/`），AgentRT 不持有 token
- 扫码 URL 形如 `meeting.tencent.com/qrcode-login.html?...&code=...`，由 `tmeet auth login` 生成，一次性有效
