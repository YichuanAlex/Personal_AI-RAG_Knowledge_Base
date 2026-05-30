# MDT准入审核Skill 参考手册

## 1. 错误码定义

| 错误码 | 含义 | 触发场景 |
|--------|------|---------|
| `DATA_NOT_FOUND` | 申请或患者数据缺失 | MCP返回空数据 |
| `DISEASE_NOT_UNIQUE` | 可定位专科但病种不唯一 | 病种识别结果不唯一 |
| `DISEASE_OUT_OF_SCOPE` | 病种不在MDT清单范围内 | 范围预检快速拒绝 |
| `SCHEMA_VALIDATION_FAILED` | Schema关键校验失败 | 事实结构校验未通过 |
| `MANUAL_GATE_TRIGGERED` | 黄灯门控触发 | 关键字段不确定/互斥证据冲突 |
| `RULESET_LOAD_FAILED` | 规则文件不可读或解析失败 | 规则YAML解析异常 |
| `RULE_EXECUTION_FAILED` | 规则执行异常 | 运行时错误 |
| `STATE_NOT_ALLOWED` | 申请状态不允许准入审核 | info_only 路径的状态提示（用于日志标记） |
| `STATE_TRANSIT_FAILED` | 状态自动更新失败 | auto_transit 路径将 01→02 更新失败 |
| `REVIEW_CONCLUSION_NOT_FOUND` | 历史审核结论不存在 | 已退回但无审核结论快照（手动退回） |

## 2. 准入驱动模式说明

| 驱动模式 | 代码 | 触发条件 | 范围预检 | 规则文件 |
|---------|------|---------|---------|---------|
| 病种驱动 | `DISEASE_DRIVEN` | `consultationLevelCode` 非977578或无此字段 | 必须执行 | `common_rules.yaml` + `{DISEASE}_rules.yaml` |
| 状态驱动（急会诊） | `STATUS_DRIVEN` | `consultationLevelCode = 977578` | 跳过 | 仅 `status_driven_rules.yaml` |

### 状态驱动子模式

| 子模式 | 代码 | SLA | 触发条件 |
|-------|------|-----|---------|
| 急会诊 | `EMERGENCY` | 10分钟 | 生命体征不稳定/突发危及生命的急症 |

### 病种驱动模式说明

- 适用场景：特定病种目录触发的MDT会诊（专病专库模式）
- 准入逻辑：诊断编码/文本匹配病种清单 → 匹配成功则进入规则推理
- 拒绝逻辑：不在病种清单范围内 → 快速拒绝（OUT_OF_SCOPE）

### 状态驱动-急会诊模式说明

- 适用场景：危及生命的急症，不限病种
- 响应要求：10分钟内到达现场
- 准入逻辑：生命体征不稳定 / 危及生命的急症 → 直接准入

## 3. 快速拒绝路径

病种驱动模式下，范围预检不通过时：
- 跳过 Step3~Step7（事实提取、校验、门控、规则推理、索引加载）
- 必须执行 Step8（结果输出，使用模板B渲染Rejected结论）

## 4. 触发方式

1. 同步API：医生工作台点击「准入审核」，`POST /admission/review`
2. 异步事件：申请状态进入「待准入」，队列消费者执行，失败最多重试2次
3. 定时补跑：规则升级后扫描失败/待复核记录，幂等键 `applicationId + ruleset_version + schema_version`
4. 快速拒绝：病种驱动模式下范围预检不通过，直接返回 Rejected(OUT_OF_SCOPE)

