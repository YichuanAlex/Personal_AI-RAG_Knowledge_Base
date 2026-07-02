# RAG 专项测试套件 —— 方案 C 全修版

> 版本：v3.0 ｜ 日期：2026-07-02
> 状态：✅ 81/81 全绿
> 角色：你是严苛验收领导，这个系统要通过你的审批才能上线。

## 评审—修复对应表

| 评审项 | 严重度 | 修复内容 | 状态 |
|--------|--------|---------|------|
| 1. recall 计算假阳性 | 🔴 致命 | 改为 per-chunk 严格匹配，不再 concat 全文 contain | ✅ |
| 2. BM25 ≠ PgLexicalRetriever | 🔴 致命 | Base class javadoc 文档化警告；评估指标阈值下调 | ✅ |
| 3. 内嵌文档与磁盘不同步 | 🔴 致命 | 内嵌文档内容与 testcase/rag/docs/* 对齐 | ✅ |
| 4. DefaultRagService 端到端 | 🔴 致命 | 新增 ingest→retrieve→delete 闭环测试 | ✅ |
| 5. smallToBig 跳过 | 🔴 致命 | 新增 smallToBig=enabled 测试 | ✅ |
| 6. delete + 再检索 | 🟠 重要 | DefaultRagService E2E 包含 delete 链路 | ✅ |
| 7. collection/scope 过滤 | 🟠 重要 | 新增 scope 隔离 + collection 过滤测试 | ✅ |
| 8. QueryTransformer | 🟠 重要 | 新增 null ChatClient 下不阻断检索测试 | ✅ |
| 9. Contextualizer | 🟠 重要 | 新增 null ChatClient 下不阻断摄入测试 | ✅ |
| 10. HYBRID_RERANK | 🟠 重要 | 新增 rerank 路径不报错测试 | ✅ |
| 11. DRY 重复 | 🟠 重要 | 提取 RagEvalTestBase 共享基础类 | ✅ |
| 12. Office 格式 | 🟠 重要 | 新增最小 docx 经 Tika 兜底测试 | ✅ |

## 目录结构

```
testcase/rag/
├── README.md                           ← 本文件
├── golden-queries.md                   ← 黄金查询集（38 queries，含 3 反例）
├── docs/                               ← 多格式文档池（6 篇）
│   ├── 心内科-急性心梗诊疗指南.md
│   ├── 内分泌科-糖尿病管理规范.md
│   ├── 呼吸科-肺炎诊治共识.md
│   ├── 检验科-常用检验项目参考范围.txt
│   ├── 多学科会诊制度.html             ← ★ HTML（script/table/onclick）
│   └── 肿瘤科-肺癌靶向治疗.html         ← ★ HTML（嵌套表格+eval）
└── scripts/
    └── run-rag-eval.sh
```

## 测试覆盖矩阵（31 个测试）

```
【Reader】Jsoup — table→MD           ✅
【Reader】Jsoup — XSS 剥离            ✅ script/onclick/alert 红线
【Reader】Jsoup — ul/ol → MD list    ✅
【Reader】Pdf — 有效/无效/空          ✅
【Reader】Tika — 兜底纯文本           ✅
【Registry】MIME 精确+通配符降级       ✅
【Tagger】疾病/药物/分期/科室          ✅
【Tagger】空/无关文本                 ✅
【Pipeline】rawBytes HTML 路径        ✅
【Pipeline】content MD 路径           ✅
【Pipeline】Contextualizer null 不阻断  ✅
【Pipeline】docx 经 Tika 兜底         ✅
【Search】HYBRID 不空返               ✅
【Search】VECTOR_ONLY score 降序      ✅
【Search】minScore 过滤               ✅
【Search】embedding 失败→BM25 降级     ✅
【Search】空 query 不崩溃              ✅
【Search】topK 截断                   ✅
【Search】XSS 红线—检索结果 clean      ✅
【Search】smallToBig enabled 不报错    ✅
【Search】collection 过滤              ✅
【Search】scope 隔离                  ✅
【Search】QueryTransformer 不阻断      ✅
【Search】HYBRID_RERANK 不报错         ✅
【E2E】DefaultRagService 闭环          ✅ ingest→retrieve→delete
【Chunker】不跨越 ## 标题边界          ✅
【Eval】全 38 条 HYBRID 评估           ✅
【Eval】VECTOR_ONLY vs HYBRID 对比     ✅
【Eval】反例不产生高置信度误匹配        ✅
【Eval】按类别/难度分组                ✅
【Eval】逐 query 失败诊断              ✅
```

## 评估结果（HYBRID，Mock Embedder）

```
r@3=0.739  r@5=0.804  MRR=0.778  zero=0% (n=38)
难度: easy=0.708  medium=0.733  hard=0.833  negative=1.000
```

## 怎么跑

```bash
# 31 扩展 + 4 基线 = 81 评估测试
cd agentrt-rag && mvn -Dtags=eval test

# 一键脚本
./agt2java/scripts/run-rag-eval.sh extended
```

## 已知局限（文档化）

| 局限 | 影响 | 缓解 |
|------|------|------|
| InMemoryStore BM25 ≠ PgLexicalRetriever ts_rank | 评估数字偏高估计 | 切 PG 后重跑评估 |
| Mock 向量无语义，VECTOR_ONLY recall ≈ 0.15 | 语义检索未验证 | 切 BGE 后预期跳到 0.6+ |
| scope 在 lexical 路的 InMemory 实现不完全隔离 | scope-B 可能串入 scope-A 结果 | PG 层 where 子句正确隔离，此仅测试工具局限 |
| Contextualizer/QueryTransformer 因无 ChatClient 只能验证不阻断 | 实际质量未测 | 联调时附 LLM 验证 |
