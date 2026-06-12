# AgentRT 第三方嵌入交付包

> 本目录为 **自包含交付单元**，可直接打包分发给第三方团队。  
> 入口文档：[`第三方嵌入对接指南.md`](./第三方嵌入对接指南.md)

---

## 目录结构

```text
third-party-embed/
├── README.md                          # 本文件
├── 第三方嵌入对接指南.md               # ★ 主文档（Maven、配置、dgspace、DB、验收）
├── config/                            # 配置模板（复制到宿主 config/）
│   ├── agentrt-embedded.properties.example
│   └── agentrt.properties.example
├── db/
│   ├── README.md
│   ├── install.sh
│   ├── schema.sql                     # 唯一建表脚本
│   └── schema/                        # 表字段 YAML
└── testcase/
    └── agentrt-properties-config.md   # 配置验收用例
```

---

## 快速开始

1. 阅读 [`第三方嵌入对接指南.md`](./第三方嵌入对接指南.md) §3–§4（Maven + 配置）
2. 执行数据库脚本（§8）：

```bash
cd db
PGHOST=127.0.0.1 PGPORT=5432 PGUSER=postgres PGPASSWORD=xxx PGDATABASE=agttest \
  bash install.sh
```

3. 复制 [`config/agentrt-embedded.properties.example`](./config/agentrt-embedded.properties.example) 到宿主工程并按环境修改

---

## 打包分发

在 `agt2java/docs` 下：

```bash
zip -r agentrt-third-party-embed.zip third-party-embed/
```

解压后目录内链接均为相对路径，可离线阅读。

---

## 仓库内位置说明

开发仓库中，本目录位于 `agt2java/docs/third-party-embed/`。  
表结构 YAML 在仓库内另有 SSOT 副本：`agt2java/docs/db_tables/`（与本包 `db/schema/` 同步维护）。
