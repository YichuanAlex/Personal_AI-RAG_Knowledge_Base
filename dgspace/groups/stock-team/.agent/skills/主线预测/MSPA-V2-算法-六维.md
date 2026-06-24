# MSPA-V2 · 算法（六维 + 相对优势）

**版本**：V2 — 合并重复维度、删除加权「主线强度」、未来畅想仅用于 T+1；新增 **涨停生态**、**相对优势**。

速查：[MSPA-V2-打分速查.md](MSPA-V2-打分速查.md) · 与 V1 对比：[MSPA-V1-V2-对比说明.md](MSPA-V1-V2-对比说明.md)

**主题簇 Theme**：与 V1 完全相同（产业链表 + 共现 + 临时簇），原始计数符号 `H_k, L_k, LB_k, C_rank_k, C_mom_k, F_k` 等同 V1 §1.3。

---

## 0. 输出项（与 V1 相同）

`Theme*`, `Score_T`, `Grade`, `Phase`, `Days`, `Theme_T+1`, `Score_T+1` — 含义不变。  
输出表格列名为 **六维 + Score_T**，并单独给出 **Δ（相对优势）**。

---

## 1. V2 六维子分（0～100）

### 1.1 `S_pop` — 人气扩散（22%）

合并 V1 的 `S_hot` + `S_concept`：

```
S_hot_v1 = min(100, 40*(H_k/8) + 35*min(L_k/5,1) + 25*min(LB_k/2,1))   # 涨停项在 V2 主要从 S_lim 体现，此处可仅用 H_k 项：40*(H_k/8)
S_con_v1 = min(100, 50*(1/C_rank_k)*10 + 30*min(max(C_mom_k,0)/0.5,1) + 20*(C_rank_k≤3?1:0))
S_pop = 0.55 * S_hot_v1 + 0.45 * S_con_v1
```

（实现时可先用 V1 子分公式再合并，避免重复手写。）

### 1.2 `S_flow` — 资金验证（22%）

与 V1 `S_flow` 公式 **相同**。

### 1.3 `S_lim` — 涨停生态（18%，V2 新增）

```
S_lim = min(100,
  40 * min(L_k / 6, 1)
  + 35 * min(LB_k / 3, 1)
  + 25 * min(H_k / 10, 1))
```

强调 **梯队与连板**，不与副线「仅涨停无人气」混淆时需结合 `S_pop`。

### 1.4 `S_cat` — 催化舆情（18%）

合并 V1 的 `S_sent` + `S_ext`：

```
S_cat = (S_sent_v1 + S_ext_v1) / 2
```

`S_sent_v1`、`S_ext_v1` 用 V1 §2.4、§2.5 公式，且 **cap 100**。

### 1.5 `S_narr` — 叙事级别（10%）

与 V1 `S_narr` 相同；无研报时 **默认 50**，勿编造。

### 1.6 `S_rel` — 相对优势（10%，V2 新增）

先算 **基础分**（不含相对项）：

```
Score_base(k) = 0.22*S_pop + 0.22*S_flow + 0.18*S_lim + 0.18*S_cat + 0.10*S_narr
```

对所有主题簇求 `Score_base` 后：

```
Δ = Score_base(k*) - Score_base(k_second)   # 在确定 k* 前后各算一次；实现时先算全部 base 再取 max
S_rel(k*) = 100 * min(Δ / 15, 1)          # 仅领先方满分；其余主题 S_rel=0
```

最终：

```
Score_T(k) = Score_base(k) + 0.10 * S_rel(k)
```

（即相对优势占最终分的 10%，且只有领先主题可获得该项满分。）

**简化实现**（推荐）：

```
Score_T(k) = Score_base(k) + 10 * min(max(Score_base(k) - second_base, 0) / 15, 1)
```

---

## 2. V2 主导主线判定

与 V1 **阈值相同**：

| 条件 | 结论 |
|------|------|
| Score_T(max) ≥ 60 且 Δ ≥ 8 | 单一主导 |
| Score ≥ 55 且 Δ < 8 | 双主线分歧 |
| Score < 55 | 无清晰主线 |

`Grade` / `Phase` / `Days` 规则与 V1 相同，但 **不再使用 `S_str` 加权**。

---

## 3. V2 持续性 · 分歧预警

| 信号 | 处理 |
|------|------|
| F_k(T)<0 且 F_k(T-1)<0 | Phase→分歧，Days 缩短 |
| 热榜↑ 资金 2 日出 | 标注「背离」，Grade 降一档 |
| 龙一炸板、同主题大跌增多 | 分歧 |

---

## 4. V2 次日预测（T+1）

**不含 `S_fut` 在 Score_T 中**；分支畅想仅写在报告文字 + T+1 模块：

```
Score_T+1(k) = 0.55*Score_T(k) + 0.25*(Momentum_k*100) + 0.20*(Persist_k*100) + Overnight修正
```

**分支接力**（原未来畅想）：

- 列出 1～3 个可验证分支 `B_i`
- 若次高 Theme 与 k* 同产业链行 → **主链内轮动**
- 若次高 Theme 不同且 Δ<8 → **可能切换主线**

**分歧预警**：若 `I_flow_2d=0` 且 `S_lim` 下降 → 置信度降为中/低。

---

## 5. V2 执行清单

```text
1～5. 同 V1 拉数
6. 对每个 k：算 S_pop, S_flow, S_lim, S_cat, S_narr → Score_base
7. 加相对优势 → Score_T；算 Δ
8. 定 Theme*, Grade, Phase, Days
9. Score_T+1
10. 输出标注版本：MSPA-V2；建议同时附 V1 对照表（用户要求双版本时）
```

---

## 6. V2 评分明细表（输出必附）

```markdown
## 主题簇评分 · MSPA-V2（T 日）
| Theme | S_pop | S_flow | S_lim | S_cat | S_narr | Score_base | S_rel | Score_T | Δ备注 |
```

---

## 7. V2 局限

- `S_rel` 依赖当日候选 Theme 数量，主题过少时 Δ 易失真。
- 不构成投资建议。
