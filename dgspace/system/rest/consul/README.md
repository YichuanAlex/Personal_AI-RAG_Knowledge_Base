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
- **consulLookup** = 可选；运行时/同步时向 Consul 查询实例用的服务名（默认 `code`，`unknown` 分区取首个 `consulServices`）
- **endpoint** = 仅 `gateway-*` 等手工分区保留静态地址；常规定时从 Consul 动态解析，**不写进 YAML**

## 与 swager 的关系

```
consul/partitions/{code}.yaml   （拓扑，无 IP）
        ↓ 同步时内存解析 Consul → 拉 /v2/api-docs
swager/partitions/{code}/*.catalog.json   （API 目录，无 IP）
        ↓ 运行时 rest_call 再查 Consul 得当前 IP:port
HTTP 调用
```

## 更新分区列表

重新探测 Consul 并生成分区 YAML（需单独脚本或手工）；Swagger 同步：

```bash
python3 agentrt/agt2java/scripts/sync-rest-swagger.py
```
