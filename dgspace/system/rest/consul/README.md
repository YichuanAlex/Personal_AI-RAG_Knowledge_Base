# Rest Consul 分区定义

Consul 地址：`172.16.9.104:8500`（DC：`winex-dc1`）

## 目录

```
consul/
├── README.md
├── partitions-index.yaml    # 23 个部署分区索引
├── consul-discovery.md      # 探测报告
└── partitions/
    └── {regFrom}.yaml       # 每个 PBC/AAIO 进程一个文件
```

## 分区模型

- **主分区 key** = `regFrom`（Akso 注册来源 PBC/AAIO 进程名）
- **consulServices** = 该进程向 Consul 注册的全部逻辑服务名（213 个合计）
- **endpoint** = 由 swagger 同步脚本从 Consul 解析并回写（`address` + `port`）

## 与 swager 的关系

```
consul/partitions/{code}.yaml
        ↓ sync-rest-swagger.py（Consul catalog → IP:port → /v2/api-docs）
swager/partitions/{code}/
```

## 更新分区列表

重新探测 Consul 并生成分区 YAML（需单独脚本或手工）；Swagger 同步：

```bash
python3 agentrt/agt2java/scripts/sync-rest-swagger.py
```
