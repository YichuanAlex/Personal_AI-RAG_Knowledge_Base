---
id: stock-team
display_name: 短线操盘
description: 操盘总管统筹五席分身会商（情绪/龙头/补涨/资金/风控），给出可追溯短线研判（非投资建议）
version: "2.1"

coordinator:
  agent: stkhds
  seat: seats/stkhds/seat.yaml

members:
  - id: emolin
    seat: seats/emolin/seat.yaml
  - id: ldrone
    seat: seats/ldrone/seat.yaml
  - id: lngtwo
    seat: seats/lngtwo/seat.yaml
  - id: fundfl
    seat: seats/fundfl/seat.yaml
  - id: riskct
    seat: seats/riskct/seat.yaml

routing_hints:
  auto_assign: false
  routes:
    - { match: "/情绪|主线|今天炒什么|能持续/", seat: emolin }
    - { match: "/龙头|龙一|中军|核心标的/", seat: ldrone }
    - { match: "/龙二|补涨|选股|弹性/", seat: lngtwo }
    - { match: "/资金|主力|净流入|价涨钱出/", seat: fundfl }
    - { match: "/风险|排雷|ST|质押|解禁|估值|财报/", seat: riskct }

discussion:
  # 仅保留后端安全网；谁说话、几轮、顺序均由总管读主会话动态 seat_queue 决定
  convergence:
    max_rounds: 12
    max_duration_ms: 7200000

---

# 短线操盘

## 受保护空间 vs 工作空间

```text
stock-team/                 ← 群组工作空间（artifacts；议题与讨论见主会话）
├── .agent/                 ← 受保护（配置、协议、skills、mcp、seats）
│   ├── group.md            ← 本文件
│   ├── seats/
│   ├── skills/
│   └── mcp/
└── artifacts/
（仓外）doppel/admin/{id}/  ← 人格 SOUL
```

**`.agent/`** 与 agent/doppel 的 `.agent` 同理：智能体不可随意改写。  
**群组根目录** 仅可选 `artifacts/`；**议题与发言均在主会话**，系统 prompt 注入 `current_topic` 防跑题。

## 一层一事

| 层 | 管什么 | 不管什么 |
|----|--------|----------|
| **group.md** | 成员索引、路由提示 | 权限细节、on_call 正文、发言/汇总规则 |
| **seats/*.yaml** | 绑定分身、skills/mcp、capabilities、role | 发言顺序、叫席 hint |
| **doppel manifest** | model、steps、SOUL | skills/mcp |
| **doppel/admin/stkhds** | 总管会务 prompt | 席位权限 |
| **群组根目录** | 可选产出（artifacts/） | — |

## 运行时合并（实现约定）

```text
有效 tools/skills/mcp = seats/{id}/seat.yaml
有效 model/steps/SOUL  = doppel manifest
seat_queue / relay_queue  = coordinator 角色默认
叫席 hint                 = seat_queue.hints → set_next_hint → 总管正文抽取 → role 兜底
```

## 成员

| 席 | 技能 |
|----|------|
| emolin | 主线预测 |
| ldrone | 主线龙一 |
| lngtwo | 主线龙二 |
| fundfl | 资金流向 |
| riskct | 估值、财报 |
| stkhds | —（总管） |

## 用户入口（v0.6）

| 入口 | 行为 |
|------|------|
| **`/讨论`** | 显式开题：总管正文开题 + seat_queue 推进（议题已在对话流） |
| **`@` / 点成员 chip** | GroupOrch DIRECT 叫该席，**不 wake 总管**（如问技能） |
| **纯文本未点名** | 系统解析或总管接话；开放议题可用 `/讨论` 避免歧义 |

详见 `docinfos/设计方案/群组设计.md` §8。

## 会商（无预置剧本）

**谁说话、怎么汇总** — 均由总管读用户议题与各席主会话发言动态决定；`group.md` 不写权重、否决或免责模板。

```
/讨论 或 OPEN_TOPIC → 总管正文开题 + seat_queue 点将
@某席 / 点名问答   → GroupOrch DIRECT（跳过总管 relay 轮，答完不 wake 总管）
GroupOrch 叫席     → 成员发言 → end_turn → 总管结合群聊记录再 seat_queue
总管认为可收敛     → 读讨论内容汇总收尾 + seat_queue pause
```

- `routing_hints` 不自动派席，仅供总管参考
- 叫席 hint 由总管 `seat_queue` 或成员 `set_next_hint` 注入，成员席 yaml 不写 on_call
- `discussion.convergence` 只是后端兜底（最多 12 轮 / 2 小时），正常由总管 `seat_queue pause` 收尾

## 权限摘要

| 能力 | 讨论席 | 总管 |
|------|--------|------|
| seat_queue / relay_queue | 角色默认无 | 角色默认有 |
| task | 可有；讨论阶段一般不用 | 执行阶段可用 |
| skill / mcp | seats 收窄 | 禁用 |
