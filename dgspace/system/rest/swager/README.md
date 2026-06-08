# Rest Swagger 本地 Catalog

> 由 `agentrt/agt2java/scripts/sync-rest-swagger.py` 根据 Consul 分区 + 实例 IP:port 自动生成。

## 目录结构

```
swager/
├── README.md
├── sync-index.json              # 最近一次同步结果摘要
└── partitions/
    └── {partition-code}/
        ├── meta.yaml            # IP:port、Consul 节点、同步时间
        ├── swagger-resources.json
        ├── groups/
        │   ├── {group}.swagger.json   # 原始 Swagger（≤8MB 才落盘）
        │   └── {group}.catalog.json   # 精简：paths/operations/tags 描述
        └── services/
            └── {consulServiceName}.meta.yaml  # 逻辑服务 → swagger group 映射
```

## 输入依赖

- 分区定义：`../consul/partitions/*.yaml`
- Consul：`../consul/partitions-index.yaml` 中的 `172.16.9.104:8500`
- 实例地址：同步时写回 `../consul/partitions/*.yaml` 的 `endpoint` 块

## 重新同步

```bash
python3 agentrt/agt2java/scripts/sync-rest-swagger.py
```

## 说明

- 同一分区（regFrom）下多个 `consulServiceName` 通常共享同一 `endpoint`（同一 JVM）
- Swagger 按 Springfox **group** 拆分；逻辑服务名与 group 名不一定一致，见 `services/*.meta.yaml` 的 `mappedSwaggerGroup`
- 超大 Swagger（如 `default` >8MB）仅保留 `*.catalog.json`，不保存完整 `*.swagger.json`
- 同步异常见 `sync-index.json` 各分区 `errors` 字段

## 已知异常（2026-06-08）

| 分区 | 问题 |
|------|------|
| unknown | 无 swagger-resources（Gateway/Coordinator） |
| winning-winex-integration-pbc | 401 需 Swagger 激活或鉴权 |
| winning-winex-mras-aaio | default 组 JSON 过大/格式异常，catalog 可能不完整 |
