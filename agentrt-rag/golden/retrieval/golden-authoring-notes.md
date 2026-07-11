# Retrieval Golden — Authoring Notes (真实语料版)

> 状态：**全部 reviewStatus = DRAFT，待人工终审**。
> 目标：让 benchmark 与检索回放的 qrel 叠加有真实意义 —— 所有 `relevantDocumentIds` / `qrels.evidenceId` 均指向 **真实已入库 chunk**（`agentrt_knowledge_chunk`，`doc_id` 形如 `ui-xxxxxxxx`，`chunk_id = doc_id#seq`），**无虚构**。
> 生成日期：2026-07-09。生成方式：本会话 LLM 从真实文档内容抽取核心 query 并做 paraphrase / hard-variant 扩写，anchor → 真实 chunk 由脚本经 `doc_id + 关键词` 在库中解析，保证 id 真实可查。

## 1. 语料来源（真实 docId）

| docId | 标题 | 科室 |
|-------|------|------|
| ui-af3456bb | 急性心肌梗死诊疗指南 | 心血管 |
| ui-ff3dc207 | 肥厚型心肌病指南测试 | 心血管 |
| ui-20542e28 | 疟疾诊疗指南 | 感染 |
| ui-11cbfe31 | 糖尿病诊疗指南 | 内分泌 |
| ui-eb946bad | 糖尿病"三师共管"诊疗模式应用指南（2024版） | 内分泌 |
| ui-9422d511 | 标准化糖尿病足等级中心建设专家指导意见（2025版） | 内分泌 |
| ui-0dfc8404 | 儿童代谢综合征临床防治指南（2025） | 儿科 |
| ui-795e46ca | 2024版《加速康复外科协会新生儿围手术期管理指南》解读 | 儿科/外科 |
| ui-e9b9d512 | 人工肝血液净化系统治疗指南（2023年版） | 肝病 |
| ui-a20c7a26 | 胆管炎摘译-v3 | 肝病 |
| ui-7cd73c8b | 《2022年AASLD PSC和胆管癌管理》摘译 | 肝病 |

> 注：DB 中同一指南存在多份重复入库（如人工肝、疟疾、糖尿病足各有 2–3 份同标题 docId）。本 golden 仅各取 **一份代表 docId**，避免重复与歧义。
> 验证 SQL（真实 id 来源）：`SELECT id, doc_id, seq FROM agentrt_knowledge_chunk WHERE doc_id='<docId>' AND content LIKE '%<关键词>%' ORDER BY seq LIMIT 1;`

## 2. 数据产物

- `retrieval-golden.jsonl`：39 条 case，字段与 `RetrievalGoldenCase` 对齐（含 `qrels` 内联 graded 0/1/2/3）。
- `retrieval-qrels.jsonl`：46 条 `(queryId, evidenceId, grade)`，由 golden 的 qrels 平铺，供检索回放与 benchmark 叠加。
- `RetrievalGoldenLoaderTest`：改为**直接加载 jsonl**（不再依赖旧 fixture `RetrievalGoldenDataProvider`，已删除），并新增真实 id 守卫：
  - evidenceId 必须匹配 `^ui-[0-9a-f]+#\d+$`，relevantDocumentIds 必须匹配 `^ui-[0-9a-f]+$`；
  - 8 类 QueryType 全覆盖、grade ∈ [0,3]、≥30 条、≥3 条含 `hardNegativeEvidenceIds`、UNANSWERABLE 必须空 qrels/空 relevant、qrels 文件与 golden 一致。
  - `mvn -pl agentrt-rag -Dtest=RetrievalGoldenLoaderTest test` 全绿（12/12）。

## 3. 分层与类型覆盖（39 条）

| QueryType | 条数 | 说明 |
|-----------|------|------|
| FACT_LOOKUP | 12 | 直接从单 chunk 抽取的事实（诊断标准/药物/剂量/组成） |
| PARAPHRASE | 3 | 同事实的口语化/换述改写（RG-013/014/015） |
| TERMINOLOGY | 2 | 术语/定义类（人工肝模式、PSC 影像诊断要点） |
| LIST | 6 | 列举类（用药清单/监测清单/适应证） |
| COMPARISON | 4 | 跨文档或同文档对比（糖尿病指南 vs 三师共管、间日疟 vs 三日疟、滤过 vs 血浆置换、PSC 两摘译） |
| MULTI_EVIDENCE | 4 | 需 ≥2 chunk 联合支撑（儿童+成人减重证据、新生儿控糖+抗感染、疟疾血液净化、HCM 遗传+机制） |
| HARD_NEGATIVE | 2 | 近义干扰：二甲双胍起始剂量（语料仅列药无名）、疟疾用青霉素（答否定） |
| UNANSWERABLE | 6 | 语料确无（幽门螺杆菌/前列腺炎/湿疹/过敏性鼻炎/甲亢/溃疡性结肠炎，已 `LIKE` 全库核对 count=0） |

难度分布：SIMPLE 15 / MEDIUM 16 / HARD 8。

## 4. 人写 / LLM 扩写标记

- **来源（source）**：全部 query 的 `expectedFact` 与 anchor 均取自上述真实 chunk 的正文，非凭空生成。
- **扩写（expansion）**：本会话 LLM 完成「核心 query 抽取 + paraphrase/hard-variant 改写 + 难度分级 + qrel 分级标注」。
- **人工撰写占比**：本次无独立人工撰写 query；如需区分，建议在终审时回填 `source: human|llm` 字段（当前 schema 未含该列，故以本笔记留痕）。
- **hardNegativeEvidenceIds 选取**：均为真实相邻近义 chunk（如 RG-032 用 `ui-af3456bb#2` 心血管用药、RG-033 用 `ui-e9b9d512#1` 人工肝自身免疫/感染），用于检验弱检索器误排。

## 5. 待人审清单（DRAFT → 终审）

- [ ] 逐条核对 `expectedFact` 与所引 chunk 原文一致（尤其剂量/数值：氯喹基质 1.2g、伯氨喹 180mg、WHtR、SINBAD/WIFI/PEDIS、胆囊息肉 8mm、结肠镜 15 岁起每 1–2 年）。
- [ ] 确认 qrel `grade` 分级合理：DIRECT_GOLD(3) 为直接给出答案的 chunk，SUPPORTING(2) 为补充，RELATED_BUT_INSUFFICIENT(1) 为相关但不充分（如 RG-032 二甲双胍仅列药无名）。
- [ ] 确认 `relevantRegionIds`：本批语料 AMI/糖尿病指南等 chunk 的 `region_ids` 为空，故多数留空；疟疾等含 `page_*_r*` 的 chunk 已带入，需确认是否需要更细粒度 region 标注。
- [ ] HARD_NEGATIVE 的 `hardNegativeEvidenceIds` 是否构成足够干扰（可考虑补 1–2 条近义跨科 near-miss）。
- [ ] UNANSWERABLE 6 条是否在后续入库语料中仍保持不可答（语料扩充后需复核）。
- [ ] 如需扩充至 ≥50 条：优先补 NUMERIC / CROSS_SECTION 类型，并增补更多科室代表 docId。
- [ ] 终审通过后，将 `reviewStatus` 由 DRAFT 改为 APPROVED（或 FINAL），并固化 jsonl 不随生成脚本变动。

## 6. 复现命令

```bash
# 1) 校验真实 id（示例）
psql -h localhost -p 5435 -U agserver -d agentrt \
  -c "SELECT id FROM agentrt_knowledge_chunk WHERE doc_id='ui-20542e28' AND content LIKE '%磷酸氯喹/磷酸伯氨喹8日疗法%' ORDER BY seq LIMIT 1;"

# 2) 加载自校验（加载 jsonl + 真实 id 守卫 + qrel 一致性）
mvn -pl agentrt-rag -Dtest=RetrievalGoldenLoaderTest test
```

## 7. 2026-07-09 人工审核追加 REVIEWED gold

经 answer-verify-sheet.md 人工核实, 以下 8 条副本块确认含答案, 追加为 DIRECT_GOLD_EVIDENCE(grade=3), 状态 DRAFT→REVIEWED:

| queryId | 追加 evidenceId | 说明 |
|---------|----------------|------|
| RG-008 | ui-95ea6697#6 | 原 gold(ui-0dfc8404#1)内容为GLP-1/手术, 非WHtR筛查, 标错; 真答案在副本块 |
| RG-009 | ui-2c2fb0b5#6 | 副本块含风险等级管理内容 |
| RG-011 | ui-f79573c3#1 | 副本块(期刊版)含三师组成定义 |
| RG-015 | ui-f79573c3#4 | 副本块(期刊版)含三师组成定义 |
| RG-016 | ui-1a3ffc66#2 | 副本块(期刊版)含人工肝定义与模式 |
| RG-020 | ui-0dfc8404#28 | 同文档另一块含减重药物列表 |
| RG-028 | ui-6748ad2c#21 | 副本块含减重药物证据来源 |
| RG-033 | ui-21a61b9a#5 | 副本块(期刊版)含抗疟治疗方案 |

注: RG-023/RG-025 人工核实为真缺口(副本块内容不充分), 保持 FAIL 不追加。
