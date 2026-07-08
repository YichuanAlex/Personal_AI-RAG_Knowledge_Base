# RAG 解析质量金标准集与阶段验收 · 顶层设计

> 日期：2026-07-07
> 状态：顶层设计，待施工
> 面向：管理者 / 施工队 / 后端 / 前端 / RAG 内核 / 标注人员
> 关联：[文档处理地基规划](./2026-07-06-rag-document-processing-foundation-plan.md) | [RAG 构建规格](./2026-07-06-rag-construction-spec.md) | [Debug Workbench](./2026-07-05-rag-debug-workbench-plan.md)

---

## 0. 管理结论

本文件解决一个管理问题：**如何在不被模型幻觉左右的前提下，客观确认 RAG 第一模块（文档解析地基）真正完成，可以放行下一阶段。**

结论先行：

1. 解析主链路已跑通（PaddleOCR-VL + Docling + DefaultQualityGate 均已实装生效），但"质量可度量、阶段可验收"这半个模块尚未建立。按现有 `2026-07-06` 规划自定的验收标准（第 736 行：无 `parsed.md`/`blocks.jsonl`/`quality.json`/benchmark 就不算完成），**第一模块当前状态是"能跑通，未验收"**。
2. 补齐的关键不是换更强的模型，而是建立一把**不会撒谎的尺子**：金标准集（golden set）+ 自动评分引擎 + 阶段验收门禁。
3. 一切"解析质量好不好"的结论，必须由 golden set 上的可复现数字给出，而不是任何模型（含豆包）的自评。模型自评是幻觉评幻觉。
4. 本设计锚定 2025-2026 工业标准（OmniDocBench v1.7 / TEDS / NED），不自创指标体系。

放行下一阶段的唯一凭据：**golden set 上全部指标达门槛 + 人工抽检与自动指标一致 + 工程验收全绿。**

---

## 1. 问题定义：为什么"感觉解析得不错"不能作为验收依据

### 1.1 三种幻觉来源

| 幻觉来源 | 表现 | 后果 |
|---|---|---|
| 解析模型幻觉 | VL 模型把流程图脑补成文字、把模糊字猜错、重复输出 | 脏数据进库 |
| 质检模型幻觉 | 用豆包/VL 质检解析结果，质检器自己也编 | 假通过 / 假失败 |
| 人的确认幻觉 | 看几页 markdown 觉得"挺好"，宣称通过 | 无数据支撑的自信 |

三者叠加，会形成"两个醉汉互相搀扶"——没有一个稳定参照物，谁也不知道谁对。

### 1.2 破解方式：引入不可动摇的参照物

金标准集（golden set）= 一批 PDF + 人工核定的"正确答案"。它是唯一不会随模型版本漂移的参照物。有了它：

- 解析质量 = 解析输出与 golden 的距离，用固定公式算，**零模型参与**。
- 质检模型（豆包）好不好，也拿 golden 校准：它标出的问题命中 golden 已知问题的比例是多少。
- 人工确认是否可信，看人工评分与 golden 自动评分的一致性（Cohen's κ）。

**金标准集本身也必须被验收**（见 §5），否则尺子歪了，量什么都白搭。

---

## 2. 评估分层：解析质量 ≠ 召回质量 ≠ 答案质量

这是最容易被混淆、也最容易被幻觉带偏的地方。第一模块**只验收 L1-L3**，严禁用"最终答案对不对"倒推解析质量。

```text
L0  文件级     解析成功/失败/超时           ← 规则，零幻觉
L1  结构级     页数/表格数/图数/块类型/bbox   ← 规则，零幻觉
L2  文本级     乱码/错字/漏字/重复/编辑距离    ← 规则 + golden
L3  语义结构级  表格行列/标题层级/阅读顺序      ← golden（TEDS/NED），必要时人工
────────────────────────────────────────
（以下不属于第一模块，后续阶段单独验收）
L4  检索级     recall@K / MRR / noise
L5  答案级     groundedness / 医疗 claim 正确性
```

裁判分离铁律：**解析用 PaddleOCR-VL，评分用规则脚本 + golden。绝不让解析模型给自己打分。**

---

## 3. 指标体系（锚定工业标准，不自创）

### 3.1 采用的标准指标

全部来自 OmniDocBench v1.7（CVPR 2025，上海 AI Lab）+ PubTabNet TEDS（ECCV 2020），是 PDF 解析评估的事实标准。

| 层 | 指标 | 定义 | 方向 | 门槛（地基阶段初值） |
|---|---|---|---|---:|
| L0 | `parse_success_rate` | 产出非空 markdown 的比例 | 高好 | ≥ 90% |
| L0 | `parser_error_visible_rate` | 失败时是否明确报错（非静默空） | 高好 | 100% |
| L1 | `region_recall` | 检出区域数 / golden 标注区域数 | 高好 | ≥ 85% |
| L1 | `page_metadata_coverage` | 带页码溯源的 block 比例 | 高好 | ≥ 80% |
| L2 | `text_NED` | 归一化编辑距离 `1 - ED/max(len)` | 高好 | ≥ 0.85 |
| L2 | `garbled_ratio` | 乱码块占比 | 低好 | ≤ 10% |
| L3 | `table_TEDS` | 树编辑距离相似度（含内容） | 高好 | ≥ 0.70 |
| L3 | `table_TEDS_S` | 树编辑距离相似度（仅结构） | 高好 | ≥ 0.80 |
| L3 | `reading_order_NED` | 阅读顺序归一化编辑距离 | 高好 | ≥ 0.80 |
| 门禁 | `empty_indexed_chunk_count` | 空 chunk 进索引数 | =0 | 0 |
| 门禁 | `rejected_block_indexed_count` | REJECTED block 进索引数 | =0 | 0 |

### 3.2 公式（施工队按此实现，不得改动定义）

```text
NED (文本/阅读顺序):
  NED(pred, gt) = 1 - EditDistance(pred, gt) / max(|pred|, |gt|)

TEDS (表格，先转 HTML 树):
  TEDS(Tp, Tg) = 1 - TreeEditDistance(Tp, Tg) / max(|Tp|, |Tg|)
  - 节点 insert/delete 代价 = 1
  - 节点 substitute：td 单元格且 colspan/rowspan 相同时，
    代价 = 单元格内容的归一化 Levenshtein 距离；否则代价 = 1
  TEDS-S: 同上但去除单元格内容节点，只比结构

端到端总分 (OmniDocBench 口径，仅作参考展示):
  Overall = [(1 - text_ED) × 100 + table_TEDS + formula_CDM] / 3
```

### 3.3 抗"假性偏低"的规范化（关键，易被忽略）

LlamaIndex 2025 指出：连续指标会惩罚标点、空格、换行等无害差异，导致数字假性偏低、误导验收。评分前**必须规范化**：

1. 去 markdown 装饰符（`**`、`#`、多余 `|`）后比对文本。
2. 统一空白：连续空白折叠为单空格，去行首尾空白。
3. 全半角、中英标点归一。
4. 表格统一转 HTML 规范形态再算 TEDS。

规范化规则写死在评分引擎，golden 标注与预测**走同一套规范化**，保证可比。

### 3.4 门槛来源说明

上表门槛是**地基阶段验收线，非生产标准**。依据：OmniDocBench 上 PaddleOCR-VL 表格 TEDS 达 93.5、文本编辑距离 SOTA 约 0.02（即 NED≈0.98）。我们取远低于 SOTA 的保守线（表格 0.70、文本 NED 0.85），确保"过线"是真过而非勉强。样本集扩大后逐步上调，调整需记录到本文件变更史。

---

## 4. 金标准集设计（施工队与标注人员共用）

### 4.1 样本构成（覆盖矩阵，不是随便挑）

第一版目标 **30 份 PDF / 约 120-150 页**。按"文档类型 × 难度 × 医疗特性"三维覆盖：

| 维度 | 取值 | 最少样本 |
|---|---|---:|
| 版式 | 纯文本 / 单栏 / 双栏多栏 / 图文混排 | 每类 ≥ 4 |
| 难点 | 复杂表格 / 数学或化学公式 / 流程图 / 扫描件（无文本层）/ 手写签章 | 每类 ≥ 3 |
| 来源 | 原生数字 PDF / 扫描 PDF / 混合 | 覆盖三种 |
| 医疗特性 | 检验报告单 / 诊疗指南 / 药品说明书 / 病历 / 医学文献 | 每类 ≥ 3 |

单份不必标全文，标**可验证锚点**即可（下节）。总量控制在标注人力可承受、又能触发各类失败模式。

> 依据：OmniDocBench 用 981 页覆盖 9 类文档。我们地基阶段不追求覆盖广度，追求**每类难点都至少能被触发到**，30 份是"够触发失败模式的最小集"。后续按 §8 扩到 100+ 份。

### 4.2 标注 Schema（golden 存储格式）

每份 PDF 一个 `golden/<doc_id>.json`。**只标可客观验证的锚点，不标主观感受。**

```json
{
  "docId": "med-report-001",
  "sourcePath": "golden/pdfs/med-report-001.pdf",
  "docType": "lab_report",
  "difficulty": ["complex_table", "scanned"],
  "language": "zh",
  "pageCount": 3,
  "annotator": "标注人A",
  "reviewedBy": "复核人B",
  "annotatedAt": "2026-07-08",
  "guidelineVersion": "1.0",

  "pages": [
    {
      "page": 1,
      "regions": { "title": 1, "text": 4, "table": 1, "figure": 0 },
      "readingOrder": ["title", "text", "text", "table", "text"],
      "textAnchors": [
        { "type": "must_contain", "value": "血常规检查报告", "page": 1 },
        { "type": "must_contain", "value": "白细胞计数", "page": 1 },
        { "type": "must_not_contain", "value": "页码 第1页 共3页", "reason": "页眉页脚不应进正文" }
      ],
      "tables": [
        {
          "tableId": "t1",
          "rows": 8,
          "cols": 4,
          "html": "<table><tr><td>项目</td><td>结果</td>...</table>",
          "keyCells": [
            { "row": 2, "col": 2, "value": "6.5" },
            { "row": 3, "col": 3, "value": "偏高" }
          ]
        }
      ],
      "formulas": []
    }
  ],

  "docLevel": {
    "hasTextLayer": false,
    "expectedOcr": true,
    "knownIssues": ["第2页表格跨页", "第3页有手写签名"]
  }
}
```

标注分层，投入产出比最高：

- **必标（低成本高价值）**：每页区域计数、表格行列数、表格 `keyCells` 关键单元格、`must_contain`/`must_not_contain` 文本锚点、阅读顺序序列。
- **选标（高价值高成本）**：完整表格 HTML（用于 TEDS）、公式 LaTeX。优先给"复杂表格"类样本标全 HTML。
- **不标**：全文逐字（成本爆炸、维护地狱）。文本保真用 `must_contain` 锚点 + 抽样段落 NED 替代。

### 4.3 标注规范（Annotation Guideline v1.0，防止标注漂移）

必须先写规范再标注，否则两个人标出两套 golden，尺子自身就不可信。规范至少定义：

1. 什么算"一个表格"（跨页表算一个还是两个）。
2. 页眉/页脚/水印一律 `must_not_contain`。
3. 表格行列数怎么数（合并单元格算法：按 OmniDocBench，colspan/rowspan 展开前的逻辑行列）。
4. 阅读顺序按人类自然阅读（双栏先左后右）。
5. 公式一律 LaTeX，化学式特殊标记。
6. 扫描件：`hasTextLayer=false` + `expectedOcr=true`，禁止标"应为空"。

规范文件：`golden/GUIDELINE.md`，版本号写进每个标注文件的 `guidelineVersion`。

---

## 5. 金标准集自身的质量验收（尺子先验收）

金标准集不是标完就信。**先证明尺子准，再用尺子量。**

### 5.1 标注质量门槛

| 项 | 方法 | 门槛 |
|---|---|---:|
| 双人独立标注一致性 | 抽 20% 样本双标，算 Cohen's κ（区域计数、表格行列） | κ ≥ 0.75 |
| 复核覆盖 | 每份 golden 至少 1 人复核 | 100% |
| Schema 合法性 | JSON schema 校验 + 行列数与 keyCells 自洽 | 0 错误 |
| 锚点可判定性 | `must_contain` 在原 PDF 中人工确认存在 | 100% |

> 依据：Cohen's κ 是标注一致性公认指标，κ≥0.75 属"实质一致"。κ 低说明标注规范有歧义，回炉改 GUIDELINE，不是硬标。

### 5.2 尺子的自检

评分引擎写完后，用一个"人工构造的完美预测"（直接拿 golden 当预测）喂进去，所有指标必须≈满分。若不满分，说明规范化或公式实现有 bug——**尺子有问题，先修尺子**。

---

## 6. 自动评分引擎（施工队实现，纯规则零模型）

### 6.1 职责

输入：某解析器对 golden PDF 的解析产物（`blocks.jsonl` + `parsed.md`）。
输出：`report/<parser>/<doc_id>.json`（逐文档指标）+ `report/<parser>/summary.json`（聚合指标 + 门槛对照）。

**全程不调用任何大模型。** 这是抗幻觉的核心保证。

### 6.2 实现要点

1. NED：标准 Levenshtein，先走 §3.3 规范化。
2. TEDS：表格转 HTML 树，用 Zhang-Shasha 或 APTED 树编辑距离算法（有成熟库，勿自造）。
3. region_recall / 计数类：直接对比 golden 与 blocks.jsonl 的区域标签统计。
4. 阅读顺序：block 序列转类型序列，与 golden `readingOrder` 算 NED。
5. 门禁类（empty/rejected 进索引数）：读入库记录核对。

### 6.3 输出必须可复现

一条命令跑完全集，产出固定格式报告。同样输入两次运行结果必须完全一致（无随机性）。这是"数字不撒谎"的前提。

建议入口（对齐现有 spec 里提到但未实现的 benchmark）：
```text
mvn -pl agentrt-rag test -Dtest=ParseGoldenBenchmark
# 或 POST /api/rag-debug/parser/benchmark  (Debug Workbench 触发)
```

---

## 7. 豆包 / VisionCrossChecker 的正确定位

用户核心疑问："非得用豆包吗？效果好不好？"

### 7.1 结论

**不是必须。豆包是 L2/L3 的"差异标注器"，不是质量裁判。**

- 尺子是 golden set（§4-6），零模型、零幻觉。
- 豆包（或任何 VL）只在 golden 覆盖不到的存量文档上，做"这里可能有问题"的**提示**，最终对错由 golden 或人工裁定。
- 豆包可随时替换为 Qwen2.5-VL / GLM-4V，接口层抽象，不锁死单一供应商。

### 7.2 豆包为什么不能当裁判（工业证据）

2025 多篇研究（NeurIPS 2024 / IJCNLP 2025 / LangChain / Deepchecks）一致结论：

1. LLM/VL judge 有 **self-preference bias**（偏爱自己或同源模型的输出）、**positional bias**（换个位置结论翻转）、**verbosity bias**。
2. judge 分数必须用人工 golden 校准，否则不可信。
3. 低分要自动重跑确认，单 judge 不可靠，需多 judge 投票 + 人工兜底。

拿一个有这些偏见、且自己会幻觉的模型去当解析质量的最终裁判，等于用歪尺子量歪尺子。

### 7.3 豆包接入的正确次序（先规则，后模型）

```text
第1层 规则质检（DefaultQualityGate，已实装）  ← 拦掉明显乱码/空文本/断表，零成本
第2层 双解析器交叉（PaddleOCR-VL vs Docling） ← 两解析器输出差异定位可疑页，零模型
第3层 豆包视觉交叉（VisionCrossChecker）      ← 仅对前两层标记的可疑页做视觉复核，输出 flag
第4层 golden / 人工裁定                        ← flag 的对错由此确认
```

先把第 1、2 层做满，能拦 ~80% 明显问题。豆包只补剩下语义级的 20%，且其输出永远是"待确认 flag"，不是"判决"。

### 7.4 如何量化豆包到底有没有用

在 golden set 上验证豆包价值（而非凭感觉）：

| 指标 | 含义 | 期望 |
|---|---|---|
| 豆包 flag 命中率 | 豆包标记的问题 ∩ golden 已知问题 / 豆包全部 flag | 越高越准 |
| 豆包漏报率 | golden 已知问题中豆包没标出的比例 | 越低越好 |
| 豆包误报率 | 豆包标了但 golden 说没问题的比例 | 越低越好 |

命中率低、误报率高 → 豆包在本场景无用，果断不接，省钱省延迟。**用数据决定用不用豆包，不用感觉。**

---

## 8. 阶段验收流程（不被幻觉左右的评审机制）

### 8.1 每轮评审 = 一张对照表（5 分钟看完）

任何解析器/参数/门禁改动后，Debug Workbench 或 benchmark 出这张表。评审只看数字与状态，不读模型自夸文字。

```text
指标                    门槛      本轮     上轮     状态
parse_success_rate      ≥0.90    0.93     0.91     PASS
text_NED                ≥0.85    0.91     0.89     PASS
table_TEDS              ≥0.70    0.68     0.71     FAIL  ← 阻塞项
table_TEDS_S            ≥0.80    0.82     0.83     PASS
garbled_ratio           ≤0.10    0.03     0.05     PASS
region_recall           ≥0.85    0.88     0.87     PASS
page_metadata_coverage  ≥0.80    0.45     0.44     FAIL  ← 阻塞项(toLegacyDocument拍平)
empty_indexed_chunk     =0       0        0        PASS
rejected_block_indexed  =0       0        0        PASS
```

红=阻塞项。有任一红项，第一模块不放行。

### 8.2 抗幻觉三铁律（写进评审 checklist）

1. **数字优先于描述**：看指标，不看"解析得很好"。
2. **裁判被裁判分离**：评分引擎不含解析模型。
3. **人工抽检兜底**：每轮随机抽 5 份人眼过一遍，与自动指标对齐；若人眼与指标背离（差异 >10%），先修尺子/规范化再看结果，不是改结论迁就。

### 8.3 低分复核机制

单份文档某指标异常低时，按 LLM-as-judge 最佳实践：自动重跑一次确认（排除偶发），仍低则进人工队列，判定是"解析真差"还是"golden 标错"。golden 标错则回炉修 golden（尺子迭代）。

---

## 9. 第一模块（文档解析地基）DONE 的硬门槛

以下**全绿**才可宣称第一模块完成、放行下一阶段。任一未达即未完成。

### 9.1 尺子就绪

- [ ] `golden/GUIDELINE.md` v1.0 完成。
- [ ] golden set ≥ 30 份 PDF，按 §4.1 覆盖矩阵，全部标注 + 复核。
- [ ] 标注一致性 Cohen's κ ≥ 0.75（§5.1）。
- [ ] 评分引擎自检通过（golden 当预测喂入得满分，§5.2）。

### 9.2 指标达标

- [ ] §3.1 全部指标在 golden set 上达门槛。
- [ ] `empty_indexed_chunk_count = 0` 且 `rejected_block_indexed_count = 0`（硬约束）。
- [ ] 人工抽检 5 份，结论与自动指标一致（误差 <10%）。

### 9.3 产物落盘（补齐现有硬缺口）

- [ ] `parsed.md` / `blocks.jsonl` / `quality.json` 真实落盘（当前落盘字段全传 null，须修复）。
- [ ] chunk 携带页码/block 溯源（当前 `toLegacyDocument()` 拍平丢失，须修复）。
- [ ] benchmark 报告可一条命令复现。

### 9.4 工程验收

- [ ] `mvn -q -pl agentrt-rag test` 通过。
- [ ] 影响 backend 时相关测试通过。
- [ ] 前端 TypeScript 检查通过。
- [ ] 按 AGENTS 要求：改运行链路后重启 backend + 浏览器端到端验证（禁止仅 curl/mvn 就宣称浏览器已验证）。
- [ ] 不改 `chatmsg`；不破坏 `/api/knowledge/upload-file`、`/api/knowledge/retrieve-test`。

---

## 10. 施工顺序（严格串行，不得跳步）

```text
Step 1  写 golden/GUIDELINE.md 标注规范
Step 2  收集 30 份覆盖矩阵 PDF，标注 + 双人一致性校验(κ≥0.75)
Step 3  实现自动评分引擎(NED/TEDS/计数)，用 golden 自检(得满分)
Step 4  修复两硬缺口: 产物落盘 + chunk 页码溯源
Step 5  跑 benchmark，出对照表，达门槛
Step 6  (可选) 接第2层双解析器交叉，再评估是否接豆包(用§7.4数据决定)
Step 7  人工抽检 5 份对齐，全绿 → 宣称第一模块完成
```

Step 1-3 是尺子，必须先于一切。**没有尺子先做优化，等于闭眼调参。**

---

## 11. 风险与取舍

| 风险 | 处理 |
|---|---|
| 标注人力不足 | 采用锚点标注(§4.2)而非全文；复杂表格才标全 HTML |
| golden 标错反而误导 | §5 尺子先验收 + §8.3 低分回炉修 golden |
| 门槛拍太高/太低 | §3.4 保守初值，扩样本后按变更史上调 |
| 豆包被误当裁判 | §7 明确定位为 flag 器，判决权在 golden/人工 |
| 指标假性偏低 | §3.3 强制规范化，golden 与预测同管线 |
| 解析质量与召回质量混淆 | §2 分层，第一模块只验 L1-L3 |

---

## 12. 给管理者的一句话总结

第一模块现状是"引擎能跑，但没装仪表盘"。本设计就是那块仪表盘：一批人工核定的 golden PDF + 一个零模型的评分引擎 + 一张阶段对照表。装好仪表盘、指针全部进绿区、人眼抽检与仪表一致，才是第一模块真正完成、可以踩油门进下一阶段的时刻。豆包不是发动机也不是仪表，它只是"副驾驶提醒你注意某处"，要不要请这个副驾驶，由仪表盘上的命中率数据决定，不由感觉决定。
