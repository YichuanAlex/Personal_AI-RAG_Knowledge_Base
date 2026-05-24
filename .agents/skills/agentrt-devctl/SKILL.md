---
name: agentrt-devctl
description: AgentRT 本地开发环境启停与状态检查。在用户要求启动/停止服务、查端口、看日志、或 MCP 联调前使用。
---

# AgentRT 开发环境控制

## 工作目录

```bash
cd /Users/admin/Documents/agentrt
```

## 常用命令

```bash
./devctl.sh status              # 查看各服务状态
./devctl.sh restart all         # 重启全部（不确定时用）
./devctl.sh restart agt2java    # 仅 Java 后台
./devctl.sh restart chatmsg     # 仅前端
./devctl.sh stop all            # 停止全部
```

## 服务与端口

| 服务 | 端口 | URL |
|------|------|-----|
| agt2java | 5700 | http://127.0.0.1:5700/agentrt |
| chatmsg | 3700 | http://127.0.0.1:3700 |
| ihsmdt 后端 | 8091 | MCP `mdt-clinical` |
| ihsmdt 前端 | 5010 | 可选 |
| PostgreSQL | 5434 | 库 `agserver` |

## 日志

- agt2java：`agentrt/agt2java/.run/logs/agentrt.log`
- ihsmdt 后端：工作区 `.run/ihsmdt_backend.log`

## MCP 联调

测临床 MCP 工具前确认 `./devctl.sh status` 中 ihsmdt-be（8091）为运行中。

## 默认 workspace

`/Users/admin/Documents/agentrt/ihsmdt/mdt-agt`（与 `application-local.yml` bundle 一致）
