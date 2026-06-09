# Rest Swagger 本地 Catalog

> 由 `RestSwaggerCatalogSync` / `sync-rest-swagger.py` 根据 Consul 分区拉取 Swagger 摘要生成。

## 目录结构

```
swager/
├── README.md
├── sync-index.json              # 最近一次同步结果摘要
└── partitions/
    └── {partition-code}/
        ├── swagger-resources.json   # 可选，同步调试
        └── {group}.catalog.json     # API 目录：operations/tags（无 IP）
```

## 输入依赖

- 分区拓扑：`../consul/partitions/*.yaml`（无 endpoint IP）
- Consul 连接：`application.yml` 的 `rest.consul`
- 同步时内存解析 Consul 实例地址拉取 `/v2/api-docs`

## 重新同步

```bash
python3 agentrt/agt2java/scripts/sync-rest-swagger.py
```

## 说明

- 运行时 `rest_call` 通过 Consul 动态解析当前 IP:port，catalog 文件不含实例地址
- Swagger 按 Springfox **group** 拆分，每个 group 一个 `*.catalog.json`
- 框架组 `ccp.server`、`winex.appfw` 不同步
- 同步异常见 `sync-index.json` 各分区 `errors` 字段
