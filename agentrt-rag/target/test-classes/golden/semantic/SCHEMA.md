# Parser 语义断言通用 Schema（T6 泛化）

把 `PscRealArtifactChunkIntegrityTest` 中散落的硬断言，抽成**数据驱动、可加载、可失败**的通用断言。
全部断言只对齐 Parser 产物（`DocumentBlock` / `ParsedArtifact`），**不触碰检索、不触碰 E2E**。

边界铁律：
- `ALIGNED_WITH_PARSER`：断言评测的是解析层结构（块类型 / 阅读顺序 / 标题层级 / 表格 / 公式 / 页码溯源）。
- `NOT_RETRIEVAL`：与 `RetrievalGoldenBenchmark` 无关，不评 recall@K / MRR / noise。
- `NOT_E2E`：不评最终答案、不调大模型、不跑全链路。

## 文件结构

```
golden/semantic/<theme>-<uiid>.json   每主题一份断言黄金
fixtures/<theme>/page_N.json          representative complex page（legacy PaddleOCR-VL res.json）
src/test/.../eval/SemanticAssertion.* 通用 schema + 类型枚举
src/test/.../eval/SemanticAssertionRunner.* 8 类断言执行器
src/test/.../eval/LegacyPaddleResLoader.*   res.json → DocumentBlock
src/test/.../eval/ParserSemanticGolden.*     黄金文件加载器
```

## 通用字段（每条断言）

| 字段 | 必填 | 说明 |
|---|---|---|
| `id` | 是 | 唯一断言 id |
| `type` | 是 | 8 类之一（见下） |
| `description` | 否 | 人读说明 |
| `severity` | 否 | `MUST`(默认) / `SHOULD`；`SHOULD` 不阻断门禁 |
| `page` | 否 | 限定到某页（1-based）。不填则全文档 |
| `params` | 是 | 类型相关参数 |

## 8 类断言与 params

### 1. TEXT_PRESENT
正文中必须出现某文本。
`params`: `text`(必), `blockType`(可选, 如 `TEXT`/`HEADING`), `caseInsensitive`(默认 true)。

### 2. TEXT_ABSENT
某文本不得在范围内出现（常用于"页码/刊头不得泄露进正文"）。
`params`: `text`(必), `scope`(`body` 默认：排除 HEADER/FOOTER/PAGE_NUMBER；`all` 全块), `caseInsensitive`(默认 true)。

### 3. READING_ORDER
某页块类型序列符合预期。
`params`: `sequence`(块类型名列表, 必), `orderMode`(`subsequence` 默认 / `exact`)。

### 4. TABLE_CELL_RELATION
某页某表格内单元格值 / 单元格关系。
`params`: `tableIndex`(默认 0), `row`,`col`,`value`(必),
可选第二单元格 `row2`,`col2`,`value2` 与 `relation`(`SAME_ROW`/`SAME_COL`/`ANY` 默认)。
值比较为"包含 + 大小写归一"。

### 5. HEADING_HIERARCHY
标题层级结构。
`params`（可组合）: `orderedLevels`(标题层级的有序子序列, 如 `[1,2,3]`),
`maxLevel`(最大层级上限), `present`(列表, 元素 `"<level>:<子串>"`, 要求某层级存在含该子串的标题)。

### 6. BOILERPLATE_ABSENT
页眉/页脚/刊头等样板不得混进正文块。
`params`: `boilerplate`(短语列表) 或 `text`(单短语), `scope`(`body` 默认), `caseInsensitive`(默认 true)。

### 7. FORMULA_PRESENCE
公式/EQUATION 块存在性。
`params`: `countAtLeast`(默认 1), 可选 `latexContains`(子串)。
检测口径：块类型为 `EQUATION` 或 `rawLabel` ∈ {formula, equation, equation_isolated, equation_inline, inline_formula, formula_number}。

### 8. SOURCE_GROUNDING
内容块页码溯源覆盖率 + 可选文本定位。
`params`: `minPageCoverage`(默认 1.0, 内容块中 `pageNumber>0` 的比例),
可选 `groundedText` + `groundedPage`(指定文本须落在某页)。

## 自查可失败性

`ParseGoldenBenchmark.semanticAssertions_selfCheckFailability` 对每份黄金：
1. 用真实/代表 fixture 跑断言 → 期望 **全 MUST 通过**（golden-as-prediction 满分）。
2. 构造损坏预测（全部 `pageNumber=0`）→ 期望 **至少一条断言失败**（SOURCE_GROUNDING 掉到 0）。
证明断言不是恒 PASS。
