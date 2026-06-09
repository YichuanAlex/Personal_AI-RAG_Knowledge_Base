# Rest 分区与 Swagger Catalog

Consul 地址：`172.16.9.104:8500`（DC：`winex-dc1`）

> Swagger catalog 由 `RestSwaggerCatalogSync` / `sync-rest-swagger.py` 根据 Consul 分区拉取摘要生成。

## 目录结构

```
rest/
├── README.md
├── partitions-index.yaml        # 部署分区索引
├── sync-index.json              # 最近一次 Swagger 同步结果摘要
├── {code}.yaml                  # 每个 PBC/AAIO 进程一个分区定义（拓扑，无 IP）
└── {code}/
    ├── swagger-resources.json   # 可选，同步调试
    └── {group}.catalog.json     # API 目录：operations/tags（无 IP）
```

## 分区模型

- **主分区 key** = `regFrom`（Akso 注册来源 PBC/AAIO 进程名）
- **consulServices** = 该进程向 Consul 注册的全部逻辑服务名
- **consulLookup** = 可选；运行时/同步时向 Consul 查询实例用的服务名（默认 `code`，`unknown` 分区取首个 `consulServices`）
- **endpoint** = 仅 `gateway-*` 等手工分区保留静态地址；常规定时从 Consul 动态解析，**不写进 YAML**

## 数据流

```
{code}.yaml   （拓扑，无 IP）
        ↓ 同步时内存解析 Consul → 拉 /v2/api-docs
{code}/*.catalog.json   （API 目录，无 IP）
        ↓ 运行时 rest_call 再查 Consul 得当前 IP:port
HTTP 调用
```

## 重新同步

```bash
python3 agentrt/agt2java/scripts/sync-rest-swagger.py
```

## 说明

- 运行时 `rest_call` 通过 Consul 动态解析当前 IP:port，catalog 文件不含实例地址
- Swagger 按 Springfox **group** 拆分，每个 group 一个 `*.catalog.json`
- 框架组 `ccp.server`、`winex.appfw` 不同步
- 同步异常见 `sync-index.json` 各分区 `errors` 字段
