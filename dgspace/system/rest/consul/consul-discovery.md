# Consul 服务发现快照

> 来源：`http://172.16.9.104:8500`  
> 探测时间：2026-06-08  
> Datacenter：`winex-dc1` · Consul `1.9.17`

---

## 1. 结论摘要

| 维度 | 数量 | 说明 |
|------|------|------|
| Consul 节点 | 1（当前可见） | Leader：`172.16.9.104:8300` |
| **逻辑服务名**（Catalog） | **213** | 不含 `consul` 自身 |
| **部署分区**（regFrom PBC/AAIO） | **23** | 一个 JVM 注册多个逻辑服务名（Akso 模式） |
| **物理实例**（X-INSTANCE-SERIAL） | **24** | 同一 serial 对应同一进程实例 |

**重要**：Consul 里不是「30 个微服务 = 30 个名字」，而是 **23 个 PBC/AAIO 进程** 向 Consul 注册了 **213 个逻辑服务名**（`winning-amts-*` / `winning-bas-*` / `winning-bmts-*` / `winning-mas-*` / `winning-mds-*` / `winning-ias-*` / `winning-winex-*` 等）。

RestTool **分区建议以 `regFrom`（部署进程）为主分区**，其下挂多个 `consulServiceName`（逻辑服务名）。

---

## 2. 按 regFrom（部署分区）统计

| # | regFrom（PBC/AAIO） | 逻辑服务数 | instanceSerial |
|---|---------------------|-----------|----------------|
| 1 | winning-winex-bmts-integration-aaio | 29 | 292 |
| 2 | winning-winex-ipt-ward-pbc | 25 | 1525 |
| 3 | winning-winex-person-basic-aaio | 19 | 1538 |
| 4 | winning-winex-emr-outp-aaio | 14 | 21 |
| 5 | winning-winex-mras-aaio | 13 | 1530 |
| 6 | winning-winex-ipt-emr-pbc | 12 | 1526 |
| 7 | winning-winex-his-config-pbc | 11 | 9 |
| 8 | winning-winex-ipt-pbc | 11 | 1527 |
| 9 | winning-winex-outpatient-aaio | 11 | 15 |
| 10 | winning-winex-ipt-charting-pbc | 8 | 1524 |
| 11 | winning-winex-ipt-medical-pbc | 8 | 32 |
| 12 | winning-winex-specialized-aaio | 8 | 20 |
| 13 | winning-winex-integration-pbc | 7 | 16 |
| 14 | winning-winex-triage-aaio | 7 | 6 |
| 15 | winning-winex-ipt-biz-gateway-pbc | 6 | 1522 |
| 16 | winning-winex-ipt-fhir-his-pbc | 5 | 1523 |
| 17 | winning-winex-perinatal-ipt-aaio | 5 | 1516 |
| 18 | winning-ipt-his-outp-pbc | 4 | 1531 |
| 19 | winning-winex-ipt-std-fhir-pbc | 4 | 14 |
| 20 | unknown | 3 | 7, 17, 23 |
| 21 | winning-winex-tmts-aaio | 2 | 12, 20 |
| 22 | winning-dmts-masterdata-usage-statistics | 1 | 23 |
| 23 | winning-winex-pacs-aaio | 1 | 57 |

配置文件已生成：`partitions-index.yaml` + `partitions/*.yaml`（每个 regFrom 一个文件，内含全部 consul 服务名列表）。

---

## 3. 按逻辑服务名层级前缀（amts/bas/bmts…）

| 前缀 | 数量 | 含义（WinEx 分层） |
|------|------|-------------------|
| winning-amts-* | 22 | 应用层 AMts |
| winning-bas-* | 28 | 基础层 BAS |
| winning-bmts-* | 24 | 业务中台 BMTS |
| winning-mas-* | 18 | 主数据应用 MAS |
| winning-mds-* | 22 | 主数据 MDS |
| winning-ias-* | 14 | 集成/access IAS |
| winning-winex-* | 58 | PBC 进程自身注册名 |
| 其他 | 27 | emr/fhir/coordinator/gateway 等 |

---

## 4. 物理实例（X-INSTANCE-SERIAL）

| serial | 注册服务数 | regFrom |
|--------|-----------|---------|
| 292 | 29 | winning-winex-bmts-integration-aaio |
| 1525 | 25 | winning-winex-ipt-ward-pbc |
| 1538 | 19 | winning-winex-person-basic-aaio |
| 21 | 15 | winning-winex-emr-outp-aaio, winning-winex-ipt-emr-pbc |
| 1530 | 13 | winning-winex-mras-aaio |
| 9 | 11 | winning-winex-his-config-pbc |
| 15 | 11 | winning-winex-outpatient-aaio |
| 1526 | 11 | winning-winex-ipt-emr-pbc |
| 1527 | 11 | winning-winex-ipt-pbc |
| 1524 | 8 | winning-winex-ipt-charting-pbc |
| 32 | 8 | winning-winex-ipt-medical-pbc |
| 20 | 9 | winning-winex-specialized-aaio, winning-winex-tmts-aaio |
| 16 | 7 | winning-winex-integration-pbc |
| 6 | 7 | winning-winex-triage-aaio |
| 1522 | 6 | winning-winex-ipt-biz-gateway-pbc |
| 1523 | 5 | winning-winex-ipt-fhir-his-pbc |
| 1516 | 5 | winning-winex-perinatal-ipt-aaio |
| 1531 | 4 | winning-ipt-his-outp-pbc |
| 14 | 4 | winning-winex-ipt-std-fhir-pbc |
| 12 | 1 | winning-winex-tmts-aaio |
| 57 | 1 | winning-winex-pacs-aaio |
| 7, 17, 23 | 1 each | unknown / dmts |

---

## 5. 对 RestTool 分区设计的建议

1. **主分区 = `regFrom`（23 个 YAML）** — 与 Akso 一进程多服务名注册方式一致  
2. **子条目 = `consulServiceName`** — 每个名字可能对应不同 Swagger 分组/网关路由  
3. **待人工补齐**：每个分区文件的 `gatewayPrefix`、`summary`  
4. **Swagger 同步**：优先经 Gateway 拉 `{gatewayPrefix}/v2/api-docs`，不是对每个 consul 名直连 IP  
5. **不要 213 个分区文件** — 文件数 = 部署进程数（23），逻辑服务名写在各分区 `consulServices` 列表里

---

## 6. 重新探测命令

```bash
# 全部服务名
curl -s "http://172.16.9.104:8500/v1/catalog/services" | python3 -m json.tool

# 某服务实例详情
curl -s "http://172.16.9.104:8500/v1/catalog/service/winning-winex-ipt-pbc"
```

---

## 7. 备注

- 存在拼写异常服务名：`winnning-winex-person`（三个 n）
- `consul` 服务自身也在 catalog 中
- 健康检查共 222 条；`winning-hec-cis-external` 有 7 个实例（catalog 列表中可能未完全展示）
