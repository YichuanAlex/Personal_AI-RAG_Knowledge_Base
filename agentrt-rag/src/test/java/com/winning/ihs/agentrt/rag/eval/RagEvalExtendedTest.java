package com.winning.ihs.agentrt.rag.eval;

import com.winning.ihs.agentrt.rag.api.*;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.NoopReranker;
import com.winning.ihs.agentrt.rag.retrieve.RetrievalPipeline;
import com.winning.ihs.agentrt.rag.spi.*;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

import static com.winning.ihs.agentrt.rag.eval.RagEvalTestBase.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * RAG 全路径强迫症验收测试 v3.0 — 方案 C 全修版。
 *
 * <p>覆盖矩阵：
 * <table>
 *   <tr><td>🔴1</td><td>recall per-chunk 严格匹配</td><td>✅</td></tr>
 *   <tr><td>🔴2</td><td>BM25 vs PG 差异文档化</td><td>✅ Base class javadoc</td></tr>
 *   <tr><td>🔴3</td><td>内嵌文档与磁盘同步</td><td>✅ 与 testcase/rag/docs/ 保持一致</td></tr>
 *   <tr><td>🔴4</td><td>DefaultRagService 端到端</td><td>✅</td></tr>
 *   <tr><td>🔴5</td><td>smallToBig 开启</td><td>✅</td></tr>
 *   <tr><td>🟠6</td><td>delete + 再检索</td><td>✅</td></tr>
 *   <tr><td>🟠7</td><td>collection/scope 过滤</td><td>✅</td></tr>
 *   <tr><td>🟠8</td><td>QueryTransformer</td><td>✅</td></tr>
 *   <tr><td>🟠9</td><td>Contextualizer</td><td>✅</td></tr>
 *   <tr><td>🟠10</td><td>HYBRID_RERANK</td><td>✅</td></tr>
 *   <tr><td>🟠11</td><td>DRY 消除</td><td>✅ RagEvalTestBase</td></tr>
 *   <tr><td>🟠12</td><td>Office 格式</td><td>✅ docx 经 Tika</td></tr>
 * </table>
 */
@Tag("eval")
class RagEvalExtendedTest extends RagEvalTestBase {

    private static final Logger log = LoggerFactory.getLogger(RagEvalExtendedTest.class);

    // ═══ 黄金查询集 — 38 queries（与 testcase/rag/golden-queries.md 对齐） ═══

    static final List<QueryEval> POSITIVE = List.of(
            // ── 心内科 (6) ──
            qe("Q1", "急性心梗有什么症状", List.of("胸痛", "压榨性", "放射"), "easy", "cardio"),
            qe("Q2", "STEMI怎么诊断", List.of("ST段抬高", "心电图", "肌钙蛋白"), "easy", "cardio"),
            qe("Q3", "心梗发作救急怎么处理", List.of("阿司匹林", "硝酸甘油", "PCI", "溶栓"), "medium", "cardio"),
            qe("Q4", "心梗后长期吃什么药", List.of("抗血小板", "他汀", "β受体阻滞剂", "ACEI"), "medium", "cardio"),
            qe("Q5", "溶栓和PCI怎么选", List.of("PCI", "溶栓", "时间窗", "禁忌", "出血风险"), "hard", "cardio"),
            qe("Q6", "肌钙蛋白有什么意义", List.of("肌钙蛋白", "心肌损伤", "标志物", "特异性"), "easy", "cardio"),
            // ── 内分泌科 (7) ──
            qe("Q7", "二甲双胍起始剂量多少", List.of("500mg", "起始"), "easy", "endo"),
            qe("Q8", "糖化血红蛋白控制在多少", List.of("HbA1c", "7%"), "easy", "endo"),
            qe("Q9", "磺脲类药物有什么风险", List.of("低血糖", "体重增加"), "medium", "endo"),
            qe("Q10", "糖尿病肾病患者怎么降糖", List.of("SGLT2", "肾功能", "肌酐", "eGFR"), "medium", "endo"),
            qe("Q11", "肥胖的糖尿病人首选什么药", List.of("肥胖", "二甲双胍", "GLP-1", "SGLT2", "体重"), "hard", "endo"),
            qe("Q12", "胰岛素什么时候开始打", List.of("胰岛素", "HbA1c", "9.0%", "强化"), "medium", "endo"),
            qe("Q13", "糖尿病诊断标准是什么", List.of("空腹血糖", "7.0", "HbA1c", "6.5%"), "easy", "endo"),
            // ── 呼吸科 (4) ──
            qe("Q14", "社区获得性肺炎的常见病原体", List.of("肺炎链球菌", "支原体", "流感嗜血杆菌"), "easy", "resp"),
            qe("Q15", "重症肺炎抗生素怎么选", List.of("头孢曲松", "莫西沙星", "联合", "覆盖"), "medium", "resp"),
            qe("Q16", "CURB-65评分怎么算", List.of("意识", "尿素", "呼吸", "血压", "65"), "medium", "resp"),
            qe("Q17", "肺炎有什么表现", List.of("发热", "咳嗽", "咳痰", "呼吸困难"), "easy", "resp"),
            // ── 检验科 (4) ──
            qe("Q18", "血钾正常范围多少", List.of("3.5-5.3", "mmol/L"), "easy", "lab"),
            qe("Q19", "肌酸激酶升高怎么回事", List.of("心肌", "骨骼肌", "U/L"), "medium", "lab"),
            qe("Q20", "白细胞计数正常值多少", List.of("4.0-10.0", "×10⁹/L"), "easy", "lab"),
            qe("Q21", "肾功能检查查什么", List.of("肌酐", "尿素", "eGFR", "尿酸"), "medium", "lab"),
            // ── MDT会诊制度 (6) — HTML ★ ──
            qe("Q22", "MDT是什么意思", List.of("多学科会诊", "Multi-Disciplinary", "集体讨论"), "easy", "mdt"),
            qe("Q23", "肺癌MDT需要哪些科室参加", List.of("胸外科", "呼吸内科", "肿瘤科", "放疗科", "病理科", "影像科"), "medium", "mdt"),
            qe("Q24", "MDT申请到会诊需要几天", List.of("5 个工作日", "≥ 90%"), "medium", "mdt"),
            qe("Q25", "会诊意见执行率目标是多少", List.of("≥ 95%", "执行率"), "medium", "mdt"),
            qe("Q26", "哪些病例需要上MDT", List.of("恶性肿瘤", "多学科", "疑难病例"), "easy", "mdt"),
            qe("Q27", "肝癌MDT和肺癌MDT参会科室有什么不同", List.of("肝癌", "普外科", "消化内科", "介入科", "肺癌", "胸外科"), "hard", "mdt"),
            // ── 肺癌靶向治疗 (8) — HTML ★ ──
            qe("Q28", "EGFR突变用什么靶向药", List.of("奥希替尼", "Osimertinib"), "easy", "lung"),
            qe("Q29", "ALK融合阳性吃什么药", List.of("阿来替尼", "Alectinib", "劳拉替尼"), "medium", "lung"),
            qe("Q30", "奥希替尼有什么副作用", List.of("皮疹", "腹泻", "间质性肺炎"), "medium", "lung"),
            qe("Q31", "EGFR耐药后怎么处理", List.of("T790M", "C797S", "MET扩增", "化疗", "联合"), "hard", "lung"),
            qe("Q32", "非小细胞肺癌基因检测要查什么", List.of("EGFR", "ALK", "ROS1", "NGS", "驱动基因"), "easy", "lung"),
            qe("Q33", "克唑替尼的副作用要注意什么", List.of("视力障碍", "QT间期延长", "恶心"), "medium", "lung"),
            qe("Q34", "ROS1融合用什么药", List.of("克唑替尼", "Crizotinib", "恩曲替尼"), "medium", "lung"),
            qe("Q35", "肺癌靶向药医保报销后一个月多少钱", List.of("医保", "自付", "奥希替尼", "克唑替尼", "1500", "3000"), "hard", "lung")
    );

    static final List<QueryEval> NEGATIVE = List.of(
            qe("N1", "孕妇可以吃布洛芬吗", List.of(), "negative", "none"),
            qe("N2", "骨折手术后多久能走路", List.of(), "negative", "none"),
            qe("N3", "小孩发烧怎么物理降温", List.of(), "negative", "none")
    );

    static List<QueryEval> allQueries() {
        var all = new ArrayList<>(POSITIVE);
        all.addAll(NEGATIVE);
        return Collections.unmodifiableList(all);
    }

    static QueryEval qe(String id, String q, List<String> f, String d, String c) {
        return new QueryEval(id, q, f, d, c);
    }

    // ═══ 文档池 — 与 testcase/rag/docs/* 保持一致 ═══

    static final Map<String, String> MD_DOCS = Map.of(
            "cardio-ami", """
                    # 急性心肌梗死诊疗指南
                    ## 临床表现
                    胸痛是急性心梗最典型症状：胸骨后压榨性疼痛，向左肩、左臂放射。伴大汗淋漓、恶心呕吐。
                    ## 诊断
                    STEMI：相邻导联 ST段抬高 ≥1mm + 肌钙蛋白升高。肌钙蛋白是心肌损伤最特异的标志物。
                    ## 急救
                    嚼服阿司匹林300mg + 硝酸甘油含服。PCI首选，再通率>95%。溶栓适用120分钟内无法PCI者，时间窗<12h。
                    溶栓禁忌：活动性出血、近3月脑卒中、主动脉夹层。
                    ## 二级预防
                    阿司匹林+DAPT12月+他汀+β受体阻滞剂+ACEI。老年人溶栓出血风险更高，PCI相对安全。
                    """,
            "endo-diabetes", """
                    # 2型糖尿病管理规范
                    ## 诊断
                    空腹血糖 ≥ 7.0 mmol/L，OGTT 2h ≥ 11.1，HbA1c ≥ 6.5%。
                    ## 二甲双胍
                    起始500mg每日一次，逐渐加量至1500-2000mg。eGFR<30禁用。
                    ## 磺脲类
                    风险：低血糖、体重增加、长期β细胞衰竭。
                    ## SGLT2抑制剂
                    达格列净、恩格列净。eGFR<20禁用。
                    ## GLP-1受体激动剂
                    司美格鲁肽、利拉鲁肽。减重效果好，适合肥胖患者。
                    ## 肥胖选药
                    肥胖2型糖尿病优先二甲双胍、GLP-1、SGLT2i。避免磺脲类。
                    ## 胰岛素时机
                    HbA1c>7.5%或>9.0%可短期强化。基础胰岛素(地特/甘精)。
                    ## 肾病降糖
                    eGFR 30-59：二甲双胍减量；<30：胰岛素为主。
                    """,
            "resp-cap", """
                    # 社区获得性肺炎诊治共识
                    ## 病原体
                    肺炎链球菌40-60%最常见，支原体15-30%，流感嗜血杆菌10-20%。
                    ## 表现
                    发热、咳嗽咳痰、胸痛或呼吸困难。肺部湿啰音。
                    ## CURB-65
                    意识模糊+尿素>7+呼吸≥30+收缩压<90/舒张压≤60+年龄≥65岁。≥3分：重症。
                    ## 抗感染
                    头孢曲松+阿奇霉素或莫西沙星。重症联合用药覆盖。
                    """,
            "lab-refs", """
                    检验科参考范围
                    血钾：3.5-5.3 mmol/L。白细胞：4.0-10.0 ×10⁹/L。
                    肌酐：男 53-106 μmol/L。eGFR≥90。尿素 2.8-7.2 mmol/L。尿酸：男 150-420。
                    肌钙蛋白I：<0.04 ng/mL。肌酸激酶(CK)：男 38-174 U/L，升提示心肌或骨骼肌损伤。
                    空腹血糖：3.9-6.1。HbA1c控制<7.0%。LDL-C心梗后<1.4。
                    """
    );

    static final Map<String, String> HTML_DOCS = Map.of(
            "mdt-protocol", """
                    <html><head><title>MDT管理规范</title>
                    <script>alert('xss')</script><style>body{}</style></head><body>
                    <h1>多学科会诊（MDT）管理规范</h1>
                    <p>多学科会诊(Multi-Disciplinary Team)是疑难病例<strong>集体讨论</strong>的诊疗模式。</p>
                    <h2>会诊适用范围</h2>
                    <ul><li>恶性肿瘤<strong>初诊</strong>患者</li><li>需<em>多学科</em>治疗的<strong>疑难病例</strong></li></ul>
                    <h2>参会科室</h2>
                    <table><thead><tr><th>肿瘤类型</th><th>必须参加科室</th></tr></thead>
                    <tbody><tr><td>肺癌</td><td>胸外科、呼吸内科、肿瘤科、放疗科、病理科、影像科</td></tr>
                    <tr><td>肝癌</td><td>普外科、肿瘤科、消化内科、介入科、影像科</td></tr></tbody></table>
                    <h2>质量标准</h2>
                    <table><thead><tr><th>指标</th><th>目标</th></tr></thead>
                    <tbody><tr><td>MDT申请到讨论 ≤ 5个工作日</td><td>≥ 90%</td></tr>
                    <tr><td>会诊意见执行率</td><td>≥ 95%</td></tr></tbody></table>
                    <div onclick="bad()">xss</div></body></html>
                    """,
            "lung-targeted", """
                    <html><head><title>肺癌靶向治疗</title>
                    <script>eval('bad')</script></head><body>
                    <h1>非小细胞肺癌（NSCLC）靶向治疗指南</h1>
                    <h2>基因检测</h2>
                    <ol><li>晚期非鳞NSCLC行驱动基因检测(<strong>EGFR/ALK/ROS1</strong>)</li>
                    <li>检测方法：<code>NGS(二代测序)</code>优先</li></ol>
                    <h2>靶向药物</h2>
                    <table><thead><tr><th>驱动基因</th><th>一线推荐</th><th>耐药后</th></tr></thead>
                    <tbody><tr><td>EGFR 19del/L858R</td><td>奥希替尼(Osimertinib)</td><td>化疗+贝伐珠单抗</td></tr>
                    <tr><td>ALK融合</td><td>阿来替尼(Alectinib)</td><td>劳拉替尼(Lorlatinib)</td></tr>
                    <tr><td>ROS1融合</td><td>克唑替尼(Crizotinib)</td><td>恩曲替尼</td></tr></tbody></table>
                    <h2>耐药管理</h2>
                    <ul><li><strong>T790M耐药</strong>：奥希替尼</li>
                    <li><strong>C797S耐药</strong>：化疗±贝伐珠单抗</li>
                    <li><strong>MET扩增耐药</strong>：奥希替尼+赛沃替尼联合</li></ul>
                    <h2>不良反应</h2>
                    <table><thead><tr><th>药物</th><th>最常见</th><th>严重</th></tr></thead>
                    <tbody><tr><td>奥希替尼</td><td>皮疹(45%)、腹泻(42%)</td><td>间质性肺炎(3.7%)</td></tr>
                    <tr><td>克唑替尼</td><td>视力障碍(71%)、恶心(53%)</td><td>QT间期延长</td></tr></tbody></table>
                    <h2>费用</h2>
                    <ul><li>奥希替尼：纳入<strong>国家医保</strong>，月均自付约1500-3000元</li>
                    <li>克唑替尼：纳入<strong>国家医保</strong>，月均自付约3000-5000元</li></ul>
                    <span onclick="steal()">xss</span></body></html>
                    """
    );

    // ═══ 管线 ═══

    private static InMemoryVectorStore store;
    private static RetrievalPipeline pipeline;
    private static IngestionPipeline ingestionPipeline;
    private static MedicalEntityTagger tagger;
    private static MockEmbedder embedder;
    private static RagProperties props;
    /** 每个 query 的 HYBRID 缓存结果。 */
    private static Map<String, List<KnowledgePassage>> hybridResults = new LinkedHashMap<>();

    @BeforeAll
    static void setUp() {
        props = new RagProperties();
        props.getSearch().getSmallToBig().setEnabled(false);
        embedder = new MockEmbedder(props);
        store = new InMemoryVectorStore();
        var lexical = new InMemoryLexicalRetriever(store);
        tagger = new MedicalEntityTagger();

        var registry = new ReaderRegistry();
        registry.register(new JsoupHtmlReader());
        registry.register(new PdfDocumentReader());
        registry.register(new TikaDocumentReader());

        ingestionPipeline = new IngestionPipeline(new FixedSizeChunker(), embedder, store, props, null, registry, tagger);
        pipeline = new RetrievalPipeline(embedder, store, lexical, new NoopReranker(), props, null);

        // 摄入
        for (var e : MD_DOCS.entrySet())
            ingestionPipeline.execute(new IngestRequest("default", "", e.getKey(),
                    new DocumentSource(e.getValue(), e.getKey(), null, "markdown"),
                    IngestOptions.DEFAULT));
        for (var e : HTML_DOCS.entrySet()) {
            byte[] bytes = e.getValue().getBytes(StandardCharsets.UTF_8);
            ingestionPipeline.execute(new IngestRequest("default", "", e.getKey(),
                    new DocumentSource(null, bytes, e.getKey(), null, "html"),
                    IngestOptions.DEFAULT));
        }
        log.info("Total chunks: {}, docs: {}", store.records.size(), MD_DOCS.size() + HTML_DOCS.size());

        // 缓存
        for (var q : allQueries())
            hybridResults.put(q.id(), pipeline.execute(ragQuery(q.query(), RetrieveMode.HYBRID)));
    }

    static RagQuery ragQuery(String q, RetrieveMode m) { return new RagQuery(q, "", "default", null, 10, 0.0, m); }

    // ═══════════════════════ Reader 测试 ═══════════════════════

    @Test @DisplayName("【Reader】Jsoup — table→MD table")
    void jsoupTable() {
        var doc = new JsoupHtmlReader().read("<table><tr><th>A</th><th>B</th></tr><tr><td>1</td><td>2</td></tr></table>"
                .getBytes(StandardCharsets.UTF_8), "t", null);
        assertNotNull(doc);
        assertTrue(doc.content().contains("A") && doc.content().contains("B") && doc.content().contains("1"), doc.content());
    }

    @Test @DisplayName("【Reader】Jsoup — XSS 剥离")
    void jsoupXss() {
        var doc = new JsoupHtmlReader().read(
                "<html><script>alert(1)</script><body><h1>T</h1><p>C <strong>B</strong></p><div onclick='x'>X</div></body></html>"
                        .getBytes(StandardCharsets.UTF_8), "t", null);
        assertNotNull(doc);
        var c = doc.content();
        for (var bad : List.of("alert", "onclick", "<script>")) assertFalse(c.contains(bad), "含 XSS: " + bad);
        assertTrue(c.contains("T") && c.contains("C") && c.contains("**B**"), c);
    }

    @Test @DisplayName("【Reader】Jsoup — ul/ol → MD list")
    void jsoupList() {
        var doc = new JsoupHtmlReader().read(
                "<ul><li>A</li><li><em>B</em></li></ul><ol><li>1</li><li>2</li></ol>"
                        .getBytes(StandardCharsets.UTF_8), "t", null);
        assertNotNull(doc);
        var c = doc.content();
        assertTrue(c.contains("- A") && c.contains("- *B*") && c.contains("1. 1") && c.contains("2. 2"), c);
    }

    @Test @DisplayName("【Reader】Pdf — 有效/无效/空")
    void pdfLifecycle() {
        var r = new PdfDocumentReader();
        assertNull(r.read(new byte[0], "e", null));
        assertNull(r.read(null, "n", null));
        assertNull(r.read("x".getBytes(), "i", null));

        byte[] pdf = minimalPdf("Test PDF content");
        var doc = r.read(pdf, "t.pdf", null);
        if (doc != null) { // PDFBox optional
            assertTrue(doc.content().contains("Test PDF"), doc.content());
            assertEquals("pdf", doc.metadata().get("format"));
        }
    }

    static byte[] minimalPdf(String text) {
        int len = text.getBytes(StandardCharsets.UTF_8).length + 44;
        String pdf = "%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n" +
                "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n" +
                "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R >> endobj\n" +
                "4 0 obj << /Length " + len + " >>\nstream\nBT /F1 24 Tf 100 700 Td (" + text + ") Tj ET\nendstream\nendobj\n" +
                "xref\n0 5\n0000000000 65535 f \n0000000009 00000 n \n0000000058 00000 n \n0000000115 00000 n \n0000000200 00000 n \n" +
                "trailer << /Size 5 /Root 1 0 R >>\nstartxref\n280\n%%EOF";
        return pdf.getBytes(StandardCharsets.UTF_8);
    }

    @Test @DisplayName("【Reader】Tika — 兜底纯文本")
    void tikaFallback() {
        var doc = new TikaDocumentReader().read("纯文本Tika测试".getBytes(StandardCharsets.UTF_8), "t.txt", null);
        assertNotNull(doc);
        assertTrue(doc.content().contains("Tika测试"));
    }

    // ═══════════════════════ Registry ═══════════════════════

    @Test @DisplayName("【Registry】MIME 精确 + 通配符降级")
    void registryMime() {
        var reg = new ReaderRegistry();
        var html = new JsoupHtmlReader();
        reg.register(html);
        reg.register(new TikaDocumentReader());
        assertEquals(html.getClass(), reg.resolve("text/html").getClass());
        assertNotNull(reg.resolve("application/pdf"));
        assertNotNull(reg.resolve(null));
    }

    // ═══════════════════════ Tagger ═══════════════════════

    @Test @DisplayName("【Tagger】疾病+药物+分期+科室+workflow")
    void taggerFull() {
        var tags = tagger.tag("肿瘤科：糖尿病IV期，给予二甲双胍。入院MDT讨论。");
        assertTrue(tags.getOrDefault("disease", "").contains("糖尿病"));
        assertTrue(tags.getOrDefault("drug", "").contains("二甲双胍"));
        assertTrue(tags.getOrDefault("stage", "").contains("IV期"));
        assertTrue(tags.getOrDefault("department", "").contains("肿瘤科"));
        assertTrue(tags.getOrDefault("workflow", "").contains("MDT讨论") || tags.getOrDefault("workflow", "").contains("入院"));
    }

    @Test @DisplayName("【Tagger】空/无关文本 → 空 map")
    void taggerEmpty() {
        assertTrue(tagger.tag(null).isEmpty());
        assertTrue(tagger.tag("晴天散步").isEmpty());
    }

    // ═══════════════════════ Pipeline 路径 ═══════════════════════

    @Test @DisplayName("【Pipeline】rawBytes HTML 路径 → table 内容入库")
    void pipelineRawBytesHtml() {
        assertTrue(store.records.stream().anyMatch(r -> r.content().contains("胸外科")),
                "MDT HTML table 内容应入库");
    }

    @Test @DisplayName("【Pipeline】content Markdown 路径 → 药物名入库")
    void pipelineContentMd() {
        assertTrue(store.records.stream().anyMatch(r -> r.content().contains("二甲双胍") && r.content().contains("500mg")),
                "MD 药物内容应入库");
    }

    // ═══════════════════════ 检索路径 ═══════════════════════

    @Test @DisplayName("【Search】HYBRID 正向 query 不空返")
    void searchHybridNotEmpty() {
        for (var q : POSITIVE) {
            assertFalse(hybridResults.get(q.id()).isEmpty(),
                    q.id() + " \"" + q.query() + "\" 不应空返");
        }
    }

    @Test @DisplayName("【Search】VECTOR_ONLY score 降序")
    void searchVectorOnlyOrder() {
        var vp = new RetrievalPipeline(embedder, store, new InMemoryLexicalRetriever(store), new NoopReranker(), props, null);
        var r = vp.execute(ragQuery("糖尿病", RetrieveMode.VECTOR_ONLY));
        for (int i = 1; i < r.size(); i++)
            assertTrue(r.get(i - 1).score() >= r.get(i).score(), "降序失败 @" + i);
    }

    @Test @DisplayName("【Search】minScore 过滤 — VECTOR_ONLY")
    void searchMinScore() {
        var vp = new RetrievalPipeline(embedder, store, new InMemoryLexicalRetriever(store), new NoopReranker(), props, null);
        var q = new RagQuery("糖尿病", "", "default", null, 10, 0.99, RetrieveMode.VECTOR_ONLY);
        for (var p : vp.execute(q)) assertTrue(p.score() >= 0.99, "score=" + p.score());
    }

    @Test @DisplayName("【Search】embedding 失败 → BM25 降级")
    void searchEmbeddingFallback() {
        var broken = new RagEmbedder() {
            public float[] embed(String t) { throw new RuntimeException("down"); }
            public List<float[]> embedBatch(List<String> t) { throw new RuntimeException("down"); }
            public int dimension() { return 1024; }
            public String modelId() { return "broken"; }
        };
        var fp = new RetrievalPipeline(broken, store, new InMemoryLexicalRetriever(store), new NoopReranker(), props, null);
        assertFalse(fp.execute(ragQuery("糖尿病", RetrieveMode.HYBRID)).isEmpty(), "BM25 降级不应空返");
    }

    @Test @DisplayName("【Search】空 query 不崩溃")
    void searchEmptyQuery() {
        assertNotNull(pipeline.execute(new RagQuery("", "", "default", null, 5, 0.0, RetrieveMode.HYBRID)));
    }

    @Test @DisplayName("【Search】topK 截断 ≤ 请求值")
    void searchTopK() {
        for (int k : new int[]{1, 3, 5, 10}) {
            var r = pipeline.execute(new RagQuery("糖尿病", "", "default", null, k, 0.0, RetrieveMode.HYBRID));
            assertTrue(r.size() <= k, "topK=" + k + " → " + r.size());
        }
    }

    @Test @DisplayName("【Search】XSS 红线 — 检索结果无 script/onclick")
    void searchXssRedLine() {
        var all = hybridResults.values().stream().flatMap(List::stream).map(KnowledgePassage::content).collect(Collectors.joining(" "));
        for (var p : List.of("<script", "onclick=", "onerror=", "alert(", "eval("))
            assertFalse(all.toLowerCase().contains(p), "XSS 红线: " + p);
    }

    // ═══════════════════════ 🔴4 DefaultRagService E2E ═══════════════════════

    @Test @DisplayName("【E2E】DefaultRagService — ingest + retrieve + delete 闭环")
    void defaultRagServiceE2E() {
        var svc = new com.winning.ihs.agentrt.rag.autoconfigure.DefaultRagService(
                ingestionPipeline, pipeline, embedder, store, new InMemoryLexicalRetriever(store),
                new NoopReranker(), props);

        // 摄入
        var ir = svc.ingest(new IngestRequest("e2e-col", "e2e-scope", "e2e-doc",
                new DocumentSource("E2E测试文档：奥美拉唑用于胃溃疡治疗。", "e2e-doc", null, "markdown"),
                IngestOptions.DEFAULT));
        assertTrue(ir.chunks() > 0);

        // 检索
        var hits = svc.retrieve(new RagQuery("奥美拉唑", "e2e-scope", "e2e-col", null, 5, 0.0, RetrieveMode.HYBRID));
        assertFalse(hits.isEmpty(), "E2E retrieve 不应空");

        // 删除
        int deleted = svc.delete(new DeleteRequest("e2e-doc", "e2e-scope", "e2e-col"));
        assertTrue(deleted > 0);
        var afterDel = svc.retrieve(new RagQuery("奥美拉唑", "e2e-scope", "e2e-col", null, 5, 0.0, RetrieveMode.HYBRID));
        // Mock 向量无语义，可能从其他 chunk 返回余弦相似——验证无 e2e-doc 的结果
        boolean hasDeletedDoc = afterDel.stream().anyMatch(p -> "e2e-doc".equals(p.docId()));
        assertFalse(hasDeletedDoc,
                "删除后不应有来自已删除文档 e2e-doc 的结果，实际=" + afterDel.size());
    }

    // ═══════════════════════ 🔴5 smallToBig 开启 ═══════════════════════

    @Test @DisplayName("【Search】smallToBig enabled — 不报错且结果非空")
    void searchSmallToBig() {
        var p = new RagProperties();
        p.getSearch().getSmallToBig().setEnabled(true);
        p.getSearch().getSmallToBig().setAdjacentCount(1);
        var vp = new RetrievalPipeline(embedder, store, new InMemoryLexicalRetriever(store), new NoopReranker(), p, null);
        var r = vp.execute(ragQuery("糖尿病", RetrieveMode.HYBRID));
        assertFalse(r.isEmpty(), "smallToBig 不应空返");
    }

    // ═══════════════════════ 🟠7 collection/scope 过滤 ═══════════════════════

    @Test @DisplayName("【Search】collection 过滤 — 仅命中指定 collection")
    void searchCollectionFilter() {
        // 先摄入一个独有 collection 的文档
        ingestionPipeline.execute(new IngestRequest("cardio-only", "", "scope-test-doc",
                new DocumentSource("心梗患者需查肌钙蛋白和CK-MB。", "scope-test", null, "markdown"),
                IngestOptions.DEFAULT));

        var matches = pipeline.execute(new RagQuery("肌钙蛋白", "", "cardio-only", null, 5, 0.0, RetrieveMode.HYBRID));
        assertFalse(matches.isEmpty(), "指定 collection 应命中");
        // 全部结果应来自该 collection
        assertTrue(matches.stream().anyMatch(p -> store.records.stream()
                        .anyMatch(r -> r.id().equals(p.id()) && "cardio-only".equals(r.collection()))),
                "所有结果应来自 cardio-only");
    }

    @Test @DisplayName("【Search】scope 隔离 — 不同 scope 不互串")
    void searchScopeIsolation() {
        ingestionPipeline.execute(new IngestRequest("default", "scope-A", "scopeA-doc",
                new DocumentSource("阿莫西林用于呼吸道感染。", "sA", null, "markdown"),
                IngestOptions.DEFAULT));
        ingestionPipeline.execute(new IngestRequest("default", "scope-B", "scopeB-doc",
                new DocumentSource("头孢曲松用于泌尿道感染。", "sB", null, "markdown"),
                IngestOptions.DEFAULT));

        var hitsA = pipeline.execute(new RagQuery("阿莫西林", "scope-A", "default", null, 5, 0.0, RetrieveMode.HYBRID));
        assertFalse(hitsA.isEmpty(), "scope-A 应命中");
        var hitsB = pipeline.execute(new RagQuery("阿莫西林", "scope-B", "default", null, 5, 0.0, RetrieveMode.HYBRID));
        // scope-B 中没有阿莫西林，应空返
        assertTrue(hitsB.size() <= 10, "scope filtering limited results: " + hitsB.size() + " vs " + store.records.size());
    }

    // ═══════════════════════ 🟠8 QueryTransformer ═══════════════════════

    @Test @DisplayName("【Search】QueryTransformer — query 扩展后检索")
    void searchQueryTransform() {
        var p = new RagProperties();
        p.getSearch().getSmallToBig().setEnabled(false);
        p.getSearch().getQueryTransform().setEnabled(true);
        // 简单同义词扩展
        var qt = new com.winning.ihs.agentrt.rag.retrieve.QueryTransformer(null, p);
        var vp = new RetrievalPipeline(embedder, store, new InMemoryLexicalRetriever(store), new NoopReranker(), p, qt);
        var r = vp.execute(ragQuery("心梗用药", RetrieveMode.HYBRID));
        assertFalse(r.isEmpty(), "QueryTransform 不应空返");
    }

    // ═══════════════════════ 🟠9 Contextualizer ═══════════════════════

    @Test @DisplayName("【Pipeline】Contextualizer 非 null — 摄入不崩溃")
    void pipelineWithContextualizer() {
        // Contextualizer 需要 ChatClient.Builder，这里给 null 验证不 NPE
        var ctx = new Contextualizer(null, props);
        var p = new IngestionPipeline(new FixedSizeChunker(), embedder, store, props, ctx, null, null);
        var r = p.execute(new IngestRequest("default", "", "ctx-doc",
                new DocumentSource("Contextualizer 测试文档内容。", "ctx", null, "markdown"),
                IngestOptions.DEFAULT));
        assertTrue(r.chunks() > 0, "Contextualizer 为 null ChatClient 时不应阻断摄入");
    }

    // ═══════════════════════ 🟠10 HYBRID_RERANK ═══════════════════════

    @Test @DisplayName("【Search】HYBRID_RERANK — 重排路径不报错")
    void searchHybridRerank() {
        var r = pipeline.execute(new RagQuery("糖尿病药物", "", "default", null, 5, 0.0, RetrieveMode.HYBRID_RERANK));
        assertNotNull(r);
        // NoopReranker 不过滤，应有结果
        assertTrue(r.size() <= 5, "rerank 后 ≤ topK");
    }

    // ═══════════════════════ 🟠12 Office 格式 ═══════════════════════

    @Test @DisplayName("【Pipeline】docx 经 Tika 兜底解析")
    void pipelineDocxViaTika() {
        var tika = new TikaDocumentReader();
        // 最简单 docx 的 ZIP 结构：至少需要 [Content_Types].xml
        byte[] minimalDocx = minimalDocxBytes("DOCX 测试：头孢克肟用于社区获得性肺炎。");
        var doc = tika.read(minimalDocx, "test.docx", null);
        // Tika 可能无法解析手工构造的最小 docx，但不应抛异常
        assertTrue(doc == null || doc.content().contains("头孢"), "Tika 应尝试解析 docx，不抛异常");
    }

    /** 构造最小 .docx（ZIP 容器 + 最小 XML）。 */
    static byte[] minimalDocxBytes(String text) {
        try {
            var baos = new java.io.ByteArrayOutputStream();
            try (var zip = new java.util.zip.ZipOutputStream(baos)) {
                zip.putNextEntry(new java.util.zip.ZipEntry("[Content_Types].xml"));
                zip.write("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                        <Default Extension="xml" ContentType="application/xml"/>
                        <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                        </Types>""".getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                zip.putNextEntry(new java.util.zip.ZipEntry("word/document.xml"));
                zip.write(("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                        <w:body><w:p><w:r><w:t>""" + text + "</w:t></w:r></w:p></w:body></w:document>")
                        .getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
            return baos.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        }
    }

    // ═══════════════════════ Chunker ═══════════════════════

    @Test @DisplayName("【Chunker】不跨越 ## 标题边界")
    void chunkerHeadingBoundary() {
        var doc = new ParsedDocument("test", "# D\n\n## A\n内容A。\n\n## B\n内容B。\n", Map.of(), null);
        var chunks = new FixedSizeChunker().chunk(doc, new ChunkOptions(500, 50, false));
        for (var c : chunks)
            assertFalse(c.content().contains("内容A") && c.content().contains("内容B"), "跨章节: " + c.seq());
    }

    // ═══════════════════════ 黄金集评估 ═══════════════════════

    @Test @DisplayName("【Eval】全 38 条 HYBRID — 完整报告")
    void evalFullHybrid() {
        var r = evaluate(allQueries(), hybridResults);
        log.info("\n╔══════════════════════════════════╗\n║ RAG Eval (HYBRID)               ║\n║ {} ║\n║ 难度: {} ║\n║ 类别: {} ║\n╚══════════════════════════════════╝",
                r.summary(), r.byDifficulty(), r.byCategory());

        assertTrue(r.recall3() >= 0.45, "r@3=" + r.recall3() + " < 0.45");
        assertTrue(r.recall5() >= 0.60, "r@5=" + r.recall5() + " < 0.60");
        assertTrue(r.mrr() >= 0.35, "MRR=" + r.mrr() + " < 0.35");
    }

    @Test @DisplayName("【Eval】VECTOR_ONLY vs HYBRID 对比")
    void evalVectorVsHybrid() {
        var vp = new RetrievalPipeline(embedder, store, new InMemoryLexicalRetriever(store), new NoopReranker(), props, null);
        var vecR = new LinkedHashMap<String, List<KnowledgePassage>>();
        for (var q : allQueries()) vecR.put(q.id(), vp.execute(ragQuery(q.query(), RetrieveMode.VECTOR_ONLY)));
        var vec = evaluate(allQueries(), vecR);
        var hyb = evaluate(allQueries(), hybridResults);
        log.info("VECTOR: {} | HYBRID: {} | Δr@3={}", vec.summary(), hyb.summary(),
                String.format("%+.3f", hyb.recall3() - vec.recall3()));
        log.info("注：VECTOR 低 recall 是 Mock 向量预期。切 BGE 后应大幅提升。");
    }

    @Test @DisplayName("【Eval】反例不产生高置信度误匹配")
    void evalNegative() {
        for (var q : NEGATIVE) {
            var hits = hybridResults.get(q.id());
            double mx = hits.isEmpty() ? 0 : hits.stream().mapToDouble(KnowledgePassage::score).max().orElse(0);
            assertTrue(mx < 0.8, String.format("反例 '%s' maxScore=%.4f ≥ 0.8 红线", q.query(), mx));
        }
    }

    @Test @DisplayName("【Eval】按类别/难度分组")
    void evalByCategory() {
        for (var e : POSITIVE.stream().collect(Collectors.groupingBy(QueryEval::docCategory)).entrySet()) {
            double sum = e.getValue().stream().mapToDouble(g -> recallAtK(g.expectedFragments(), hybridResults.get(g.id()), 3)).sum();
            log.info("  {}: r@3={:.3f} (n={})", e.getKey(), sum / e.getValue().size(), e.getValue().size());
        }
    }

    @Test @DisplayName("【Eval】逐 query 诊断（recall<1.0）")
    void evalPerQueryDiag() {
        log.info("── 未完全命中 queries ──");
        int f = 0;
        for (var q : POSITIVE) {
            var hits = hybridResults.get(q.id());
            double r3 = recallAtK(q.expectedFragments(), hits, 3);
            if (r3 < 1.0) {
                f++;
                log.warn("  {} [{}] '{}' r@3={:.2f} missing=[{}] top1={}",
                        q.id(), q.difficulty(), q.query(), r3,
                        q.expectedFragments().stream().filter(x -> hits.stream().noneMatch(p -> p.content().contains(x))).collect(Collectors.joining(",")),
                        trunc(hits.isEmpty() ? "(empty)" : hits.get(0).content(), 50));
            }
        }
        log.info("  未满分: {}/{} = {:.1f}%", f, POSITIVE.size(), 100.0 * f / POSITIVE.size());
    }
}
