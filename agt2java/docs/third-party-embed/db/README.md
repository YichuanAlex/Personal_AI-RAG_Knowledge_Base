# AgentRT PostgreSQL 建表

> 对接说明：[`../第三方嵌入对接指南.md`](../第三方嵌入对接指南.md) §8  
> 表字段：[`schema/`](./schema/) 下 YAML

## 文件

| 文件 | 说明 |
|------|------|
| [`schema.sql`](./schema.sql) | **唯一建表脚本** — 会话/消息/用户 + 任务调度 |
| [`install.sh`](./install.sh) | 一键执行 `schema.sql` |

`schema.sql` **不含** `agentrt_memory*`（需 pgvector）。第三方默认 `agentrt.memory.enabled=false`；若开启记忆，使用 `agentrt.jpa.hibernate.ddl-auto=update` 或预装 pgvector 后让 JPA 建表。

## 安装

```bash
cd db

PGHOST=127.0.0.1 PGPORT=5432 PGUSER=postgres PGPASSWORD=xxx PGDATABASE=agttest \
  bash install.sh

# 非 public schema（对齐 agentrt.persistence.schema）
AGENTRT_SCHEMA=agentrt PGHOST=... PGDATABASE=... bash install.sh
```

手工：`psql ... -v ON_ERROR_STOP=1 -f schema.sql`

## 配置对齐

```properties
agentrt.store=db
agentrt.jpa.hibernate.ddl-auto=none
agentrt.job.enabled=false          # 表已建好，按需开启
agentrt.memory.enabled=false       # 默认关闭
```

## 验收

```bash
psql -h PGHOST -U postgres -d agttest -c "\dt agentrt_*"
curl http://127.0.0.1:8091/agentrt/ping
```
