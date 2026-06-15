# MSPA-V1 · 算法（八维加权）

**MSPA** = Mainline Scoring & Prediction Algorithm（主线评分与预测算法）  
**版本**：V1 — 八维输入，含 `S_str`（主线强度）、`S_fut`（未来畅想）参与当日 `Score_T`。

执行 V1 时 **必须按本文公式算分**。主题簇定义与 V2 相同，见 [MSPA-V2-算法-六维.md](MSPA-V2-算法-六维.md) §1（或直接沿用本文 §1）。

速查：[MSPA-V1-打分速查.md](MSPA-V1-打分速查.md) · 与 V2 对比：[MSPA-V1-V2-对比说明.md](MSPA-V1-V2-对比说明.md)

---

## 0. 算法输出什么

| 输出项 | 含义 |
|--------|------|
| `Theme*` | 当日得分最高的 **主题簇**（主导主线） |
| `Score_T` | 主题簇在 T 日的综合分（0～100） |
| `Grade` | S / A / B / C |
| `Phase` | 萌芽 / 主升 / 高潮 / 分歧 |
| `Days` | 预估持续交易日区间 |
| `Theme_T+1` | **次日最可能延续/接力** 的主题簇（预测，非承诺） |
| `Score_T+1` | 次日预测分（0～100） |

---

## 1. 主题簇（Theme）— 先建候选池

### 1.1 数据来源（T 日收盘）

- `ths_hot` 概念 Top15（`is_new=Y`）
- `ths_hot` 热股 Top20
- `limit_list_d` 涨停股及其概念
- `moneyflow_ind_ths` 行业净流入 Top20

### 1.2 聚类规则（按优先级）

**规则 A — 产业链表（优先）**

| ThemeID | 主题名（输出用） | 包含标签关键词（示例，可扩展） |
|---------|------------------|--------------------------------|
| T1 | 算力硬件链 | 存储、CPO、光模块、光纤、F5G、先进封装、PCB、覆铜板、服务器、液冷 |
| T2 | 电力能源 | 电力、火电、水电、绿电、电网、虚拟电厂、煤炭 |
| T3 | 军工航天 | 军工、卫星、低空、无人机 |
| T4 | 医药创新 | 创新药、CXO、医疗器械 |
| T5 | 消费复苏 | 白酒、免税、旅游、影视 |
| T6 | 汽车链 | 新能源车、智能驾驶、锂电池 |
| T7 | 地产链 | 房地产、建材、家居 |
| T8 | 其他 | 未命中以上：用当日 Top3 概念各建临时簇 |

**规则 B — 共现合并** · **规则 C — 临时簇**（同 V2 §1.2）

### 1.3 每个 Theme 的原始计数

| 符号 | 计算 |
|------|------|
| `H_k` | 热股 Top20 中，概念与 `k` 匹配的股票数（0～20） |
| `L_k` | 涨停股中属于 `k` 的数量 |
| `LB_k` | 其中连板≥2 的数量 |
| `C_rank_k` | 属于 `k` 的概念在概念热榜中 **最好名次**（1=最高，无则 99） |
| `C_hot_k` | 该概念当日 `hot` 值 |
| `C_mom_k` | 热度动量 = `C_hot_k(T) / C_hot_k(T-2) - 1`（无 T-2 则 0） |
| `F_k` | 映射到 `k` 的行业板块主力净流入合计（万元，可负） |
| `F_rank_k` | 该净流入在所有行业中的排名（1=最强） |
| `N_k` | 近 3 日 `major_news`+`rank_reason` 中命中 `k` 关键词条数 |
| `E_k` | 外围催化：0 无 / 1 中性 / 2 明确利好且映射 k |
| `R_k` | 行业研报同向：0 无 / 1 部分 / 2 近30日≥3篇同向 |

---

## 2. V1 八维子分（每项 0～100，再乘权重）

### 2.1 `S_hot` — 热点股票（18%）

```
S_hot = min(100, 40 * (H_k / 8) + 35 * min(L_k / 5, 1) + 25 * min(LB_k / 2, 1))
```

### 2.2 `S_flow` — 板块资金（18%）

```
若 F_k > 0:
  S_flow = min(100, 50 * min(F_rank_k / 10, 1) + 50 * min(F_k / F_max, 1))
若 F_k ≤ 0:
  S_flow = max(0, 30 - 10 * |F_rank_k|)
```

### 2.3 `S_concept` — 概念热度（15%）

```
S_concept = min(100,
  50 * (1 / C_rank_k) * 10
  + 30 * min(max(C_mom_k, 0) / 0.5, 1)
  + 20 * (C_rank_k ≤ 3 ? 1 : 0))
```

### 2.4 `S_sent` — 舆情发酵（15%）

```
S_sent = min(100, 35 * min(N_k / 5, 1) + 35 * I_reason + 30 * I_news)
```

### 2.5 `S_ext` — 外围事件（12%）

```
S_ext = min(100, E_k * 50 + 50 * I_us_map)
```

### 2.6 `S_narr` — 叙事宏大（7%）

```
S_narr = min(100, R_k * 40 + 30 * I_big_story + 30 * I_diffusion)
```

### 2.7 `S_fut` — 未来畅想（5%，参与当日 Score_T）

```
S_fut = min(100, 40 * B_1 + 35 * B_2 + 25 * B_3)
```

### 2.8 `S_str` — 主线强度（10%，V1 独有加权维）

```
S_str = min(100,
  25 * min(L_k / 4, 1) + 25 * min(H_k / 6, 1)
  + 25 * (F_k > 0 ? 1 : 0) + 25 * (C_rank_k ≤ 5 ? 1 : 0))
```

---

## 3. V1 综合分与主导主线判定（T 日）

### 3.1 主题综合分

```
Score_T(k) = 0.18*S_hot + 0.18*S_flow + 0.15*S_concept + 0.15*S_sent
           + 0.12*S_ext + 0.10*S_str + 0.07*S_narr + 0.05*S_fut
```

### 3.2 选出主导主线 `Theme*`

```
k* = argmax_k Score_T(k)
Δ = Score_T(k*) - Score_T(k_second)
```

| 条件 | 结论 |
|------|------|
| `Score_T(k*) ≥ 60` 且 `Δ ≥ 8` | **单一主导主线** |
| `Score_T(k*) ≥ 55` 且 `Δ < 8` | **双主线分歧** |
| `Score_T(k*) < 55` | **无清晰主线** |

### 3.3 强度等级 Grade

| Grade | 条件 |
|-------|------|
| **S** | Score≥75 且 L_k≥3 且 LB_k≥1 且 F_k>0 且 C_rank≤3 |
| **A** | Score≥65 且 L_k≥2 且 F_k>0 |
| **B** | Score≥55 |
| **C** | Score<55 |

---

## 4. 持续性：阶段与天数

见 [MSPA-V1-打分速查.md](MSPA-V1-打分速查.md) 或与 V2 相同逻辑（§4 in V2 doc）。

**失效**：Score 单日跌超 15 分、Phase→分歧、`C_rank>10` 连续 2 日。

---

## 5. V1 次日主线预测（T+1）

```
Momentum_k = 0.5 * min(max(C_mom_k, 0) / 0.5, 1) + 0.5 * I_rank_up
Persist_k = 0.6 * I_flow_2d + 0.4 * I_hot_2d
Score_T+1(k) = 0.55*Score_T(k) + 0.25*(Momentum_k*100) + 0.20*(Persist_k*100) + Overnight修正(±8~15)
```

分支接力、置信度规则同原 MSPA v1 完整版。

---

## 6. V1 执行清单

```text
1. trade_cal → T, T-1, T-2
2. ths_hot 概念×3日 + 热股 Top20
3. limit_list_d → L_k, LB_k
4. moneyflow_ind_ths T,T-1 → F_k
5. 新闻/rank_reason → N_k, I_reason, I_news
6. 建 Theme 池 → 对每个 k 算 S_hot…S_fut → Score_T
7. 定 Theme*, Grade, Phase, Days
8. Score_T+1 → 次日预测
9. 输出时标注版本：MSPA-V1
```

---

## 7. V1 评分明细表（输出必附）

```markdown
## 主题簇评分 · MSPA-V1（T 日）
| Theme | S_hot | S_flow | S_concept | S_sent | S_ext | S_str | S_narr | S_fut | Score_T |
```

---

## 8. V1 局限

- `S_str` 与 `S_hot`/`S_flow` 存在 **信息重复**，副线分数可能偏高 → 建议与 V2 对照阅读。
- 不构成投资建议。
