# 系统邮件 CLI（system_mail）

目录按 **运行时** 与 **开发态** 分开：

| 目录 | 用途 | 服务器要不要 |
|------|------|-------------|
| `dist/` | 运行产物 `cli.bundle.cjs` | ✅ 要 |
| `bin/`、`tool.yaml`、`config/` | 入口、注册、邮箱配置 | ✅ 要 |
| `dev/` | 源码、npm、构建脚本 | ❌ 不要 |

与 `system_echo` / `system_calc` / `system_ping` 一样，均采用 **cli-package + dev/（开发）+ dist/（运行时）** 布局；服务器只需 Node.js，不依赖 `node_modules`。

---

## 运行时（服务器 / 冒烟）

```text
system_mail/
├── tool.yaml
├── bin/system-mail-cli
├── dist/cli.bundle.cjs          # 依赖已内嵌
└── config/email.yaml            # 服务器单独配置
```

```bash
bin/system-mail-cli list --json
```

---

## 开发态（改源码、打 bundle）

```text
system_mail/dev/
├── package.json
├── package-lock.json
├── build-bundle.sh
├── pack-offline.sh
└── scripts/*.js                 # 源码
```

```bash
cd agentrt/dgspace/system/tools/system_mail/dev
npm install                      # 临时 node_modules，打完可删
npm run build:bundle             # → ../dist/cli.bundle.cjs
rm -rf node_modules              # 可选
```

打离线包（服务器没 git 时）：

```bash
cd dev && npm run pack:offline
# → ../system_mail-offline-node-YYYYMMDD.tar.gz
```

解压后就是「运行时」目录结构，再配 `config/email.yaml` 即可。

---

## 服务器要求

- **Node.js 18+**
- 能访问 SMTP/IMAP（内网或外网视环境而定）

配置模板：`config/email.example.yaml`
