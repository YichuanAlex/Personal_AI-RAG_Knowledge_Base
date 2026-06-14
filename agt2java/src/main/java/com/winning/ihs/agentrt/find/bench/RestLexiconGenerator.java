package com.winning.ihs.agentrt.find.bench;

import com.winning.ihs.agentrt.rest.loader.RestCatalogLoader;
import com.winning.ihs.agentrt.rest.model.RestOperation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 从 dgspace/system/rest catalog 自动生成 {@code finder/rest.yaml} L2 词典。
 * <p>
 * 基于 operation description × path/operationId 共现统计，覆盖全量 REST 接口域词汇。
 * 可选接入 winex-scripts（{@link WinexScriptsLexiconIndex}）补充前端/后端路径注释语义。
 * 手工 override 用于科室/药房等高优先级场景（覆盖同 key 的自动生成项）。
 */
public final class RestLexiconGenerator {

    private static final Pattern CN_TERM = Pattern.compile("[\\u4e00-\\u9fff]{2,12}");
    private static final Pattern EN_TOKEN = Pattern.compile("[a-z][a-z0-9_]{2,}");

    private static final int MIN_TOKEN_FREQ = 20;
    private static final int MIN_PHRASE_FREQ = 8;
    private static final int MIN_SCRIPTS_PHRASE_FREQ = 3;
    private static final int SCRIPTS_COOC_WEIGHT = 4;
    private static final int MAX_SYNONYMS = 10;

    private static final Set<String> STOP_CN = Set.of(
            "对应表名", "前台", "中台", "接口描述", "接口", "该接口用于", "来自记录域业务中台",
            "业务数据网关", "主数据前台", "公共", "内部", "外部", "网关", "必填", "废弃",
            "支持分页", "分页", "信息", "数据", "集合", "内容", "关系", "状态", "详情",
            "服务", "明细", "目录", "表信息", "日志", "文件", "分类", "限制", "通过",
            "启用", "拼音码", "五笔码", "提供给外部的会诊", "该接口用于查询病", "来自记录域业务中");

    private static final Set<String> STOP_EN = Set.of(
            "api", "v1", "v2", "get", "post", "put", "delete", "patch", "query", "update",
            "add", "save", "list", "all", "by", "example", "by_example", "usingpost",
            "usingget", "app", "bas", "mdm", "biz", "gateway");

    /** 手工高优先级 — 科室/药房等生产场景，生成器结果同 key 时被覆盖 */
    private static final Map<String, String> MANUAL_PHRASES = Map.ofEntries(
            Map.entry("有多少科室", "department list admin_department_tree dept_list all_dept 全部科室 count"),
            Map.entry("查科室", "department dept list admin_department 科室列表 query"),
            Map.entry("查询科室", "department dept list admin_department query 科室"),
            Map.entry("科室列表", "department list admin_department_tree dept_list 全部科室 outpatient_unit"),
            Map.entry("科室信息", "department admin_department 行政科室 dept_list clinical_business_unit"),
            Map.entry("科室信息查询", "admin_department department 行政科室 query 科室信息"),
            Map.entry("查询科室信息", "admin_department department 行政科室 query 科室"),
            Map.entry("全部科室", "all_dept dept_all department list 查询全部科室"),
            Map.entry("行政科室", "admin_department_tree admin_department 行政科室 list"),
            Map.entry("门诊科室", "outpatient_unit clinical_business_unit dept_list 门诊 科室"),
            Map.entry("排班科室", "dept_list_by_schedule_empl_auth schedule department list"),
            Map.entry("就诊科室", "encounter department dept schedule outpatient 科室"),
            Map.entry("有多少药房", "pharmacy drug_storage 药房列表 query list"),
            Map.entry("门诊药房", "pharmacy outp outpatient drug_storage 药房"),
            Map.entry("药房列表", "pharmacy list query drug_storage 药房"),
            Map.entry("查询", "query get search by_example"),
            Map.entry("查", "query get search"),
            Map.entry("列表", "list query all by_example")
    );

    private static final Map<String, List<String>> MANUAL_TOKENS = Map.ofEntries(
            Map.entry("科室", List.of("department", "dept", "admin", "列表", "行政", "outpatient", "clinical")),
            Map.entry("药房", List.of("pharmacy", "drug", "storage", "药库")),
            Map.entry("患者", List.of("patient", "encounter", "病人")),
            Map.entry("病历", List.of("record", "medical", "emr", "case")),
            Map.entry("医嘱", List.of("order", "inpatient", "prescription")),
            Map.entry("挂号", List.of("register", "appointment", "encounter")),
            Map.entry("排班", List.of("schedule", "shift", "dept_list")),
            Map.entry("检验", List.of("lab", "lis", "test")),
            Map.entry("检查", List.of("exam", "pacs", "study")),
            Map.entry("费用", List.of("fee", "charge", "finance", "bill")),
            Map.entry("主数据", List.of("mdm", "master", "base_mdm")),
            Map.entry("查询", List.of("query", "get", "search", "by_example")),
            Map.entry("列表", List.of("list", "all", "tree"))
    );

    public record LexiconSnapshot(
            int operationCount,
            int scriptsSourceFiles,
            Map<String, String> phrases,
            Map<String, List<String>> tokens) {}

    private RestLexiconGenerator() {}

    public static LexiconSnapshot generate(Path restRoot) throws IOException {
        return generate(restRoot, WinexScriptsLexiconIndex.resolveDefaultRoot());
    }

    public static LexiconSnapshot generate(Path restRoot, Path scriptsRoot) throws IOException {
        Map<String, Integer> termFreq = new HashMap<>();
        Map<String, Map<String, Integer>> termCooc = new HashMap<>();
        Map<String, Integer> phraseFreq = new HashMap<>();
        Map<String, Map<String, Integer>> phraseCooc = new HashMap<>();
        int opCount = 0;

        for (String partition : GoldenBatchExporter.listPartitionCodes(restRoot)) {
            for (RestOperation op : RestCatalogLoader.loadPartitionFromPath(restRoot.resolve(partition), partition)) {
                opCount++;
                ingestOperation(op, termFreq, termCooc, phraseFreq, phraseCooc);
            }
        }

        WinexScriptsLexiconIndex.ScriptsLexicon scripts = WinexScriptsLexiconIndex.build(scriptsRoot);
        WinexScriptsLexiconIndex.mergeInto(termCooc, scripts.termCooc(), SCRIPTS_COOC_WEIGHT);
        WinexScriptsLexiconIndex.mergeInto(phraseCooc, scripts.phraseCooc(), SCRIPTS_COOC_WEIGHT);
        for (Map.Entry<String, Map<String, Integer>> e : scripts.phraseCooc().entrySet()) {
            int freq = e.getValue().values().stream().mapToInt(Integer::intValue).sum();
            if (freq >= MIN_SCRIPTS_PHRASE_FREQ && isUsefulPhrase(e.getKey())) {
                phraseFreq.merge(e.getKey(), freq, Integer::sum);
            }
        }
        for (Map.Entry<String, Map<String, Integer>> e : scripts.termCooc().entrySet()) {
            int freq = e.getValue().values().stream().mapToInt(Integer::intValue).sum();
            if (freq >= MIN_SCRIPTS_PHRASE_FREQ && isUsefulTerm(e.getKey())) {
                termFreq.merge(e.getKey(), freq, Integer::sum);
            }
        }

        Map<String, String> phrases = new LinkedHashMap<>();
        phraseFreq.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_PHRASE_FREQ)
                .filter(e -> isUsefulPhrase(e.getKey()))
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(Map.Entry::getKey))
                .forEach(e -> phrases.put(e.getKey(), topSynonyms(phraseCooc.get(e.getKey()))));

        Map<String, List<String>> tokens = new LinkedHashMap<>();
        termFreq.entrySet().stream()
                .filter(e -> e.getValue() >= MIN_TOKEN_FREQ)
                .filter(e -> isUsefulTerm(e.getKey()))
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(Map.Entry::getKey))
                .forEach(e -> tokens.put(e.getKey(), topSynonymList(termCooc.get(e.getKey()))));

        phrases.putAll(MANUAL_PHRASES);
        for (Map.Entry<String, List<String>> e : MANUAL_TOKENS.entrySet()) {
            tokens.put(e.getKey(), e.getValue());
        }

        return new LexiconSnapshot(opCount, scripts.sourceFiles(), phrases, tokens);
    }

    static boolean isStopEnglish(String token) {
        return STOP_EN.contains(token);
    }

    public static String toYaml(LexiconSnapshot snapshot) {
        StringBuilder sb = new StringBuilder();
        sb.append("# REST 工具检索 L2 词典 — RestLexiconGenerator 从 dgspace/system/rest + winex-scripts 自动生成\n");
        sb.append("# 重新生成: mvn exec:java -Dexec.mainClass=...RestLexiconGenerator \\\n");
        sb.append("#   -Dexec.args=\"../dgspace/system/rest src/main/resources/finder/rest.yaml\"\n");
        sb.append("# 可选环境变量 WINEX_SCRIPTS_ROOT 指向 winex-scripts 根目录\n\n");
        sb.append("domain: rest\n");
        sb.append("version: 2\n");
        sb.append("generatedOperations: ").append(snapshot.operationCount()).append('\n');
        sb.append("scriptsSourceFiles: ").append(snapshot.scriptsSourceFiles()).append('\n');
        sb.append("phraseCount: ").append(snapshot.phrases().size()).append('\n');
        sb.append("tokenCount: ").append(snapshot.tokens().size()).append("\n\n");

        sb.append("phrases:\n");
        snapshot.phrases().forEach((k, v) -> sb.append("  ").append(yamlKey(k)).append(": ")
                .append(yamlScalar(v)).append('\n'));

        sb.append("\ntokens:\n");
        snapshot.tokens().forEach((k, syns) -> {
            sb.append("  ").append(yamlKey(k)).append(": [");
            sb.append(syns.stream().map(RestLexiconGenerator::yamlScalar).collect(Collectors.joining(", ")));
            sb.append("]\n");
        });
        return sb.toString();
    }

    public static void write(Path restRoot, Path outputYaml) throws IOException {
        write(restRoot, WinexScriptsLexiconIndex.resolveDefaultRoot(), outputYaml);
    }

    public static void write(Path restRoot, Path scriptsRoot, Path outputYaml) throws IOException {
        LexiconSnapshot snap = generate(restRoot, scriptsRoot);
        Files.writeString(outputYaml, toYaml(snap), StandardCharsets.UTF_8);
        System.out.printf("Wrote %s — ops=%d scriptsFiles=%d phrases=%d tokens=%d%n",
                outputYaml, snap.operationCount(), snap.scriptsSourceFiles(),
                snap.phrases().size(), snap.tokens().size());
    }

    public static void main(String[] args) throws IOException {
        Path restRoot = args.length > 0 ? Paths.get(args[0]) : ProductionCatalogBench.DSPACE_REST;
        Path out = args.length > 1 ? Paths.get(args[1])
                : Paths.get("src/main/resources/finder/rest.yaml").toAbsolutePath().normalize();
        Path scriptsRoot = args.length > 2 ? Paths.get(args[2]) : WinexScriptsLexiconIndex.resolveDefaultRoot();
        if (!Files.isDirectory(restRoot)) {
            System.err.println("REST root not found: " + restRoot);
            System.exit(1);
        }
        if (scriptsRoot == null || !Files.isDirectory(scriptsRoot)) {
            System.err.println("WARN: winex-scripts not found, generating catalog-only lexicon "
                    + "(set WINEX_SCRIPTS_ROOT or pass 3rd arg)");
        }
        write(restRoot, scriptsRoot, out);
    }

    private static void ingestOperation(RestOperation op,
                                        Map<String, Integer> termFreq,
                                        Map<String, Map<String, Integer>> termCooc,
                                        Map<String, Integer> phraseFreq,
                                        Map<String, Map<String, Integer>> phraseCooc) {
        String desc = joinDesc(op.summary(), op.description());
        List<String> eng = englishTokens(op.path(), op.operationId());
        if (desc.isEmpty() && eng.isEmpty()) {
            return;
        }

        Set<String> seenTerms = new HashSet<>();
        Matcher m = CN_TERM.matcher(desc);
        while (m.find()) {
            String term = m.group();
            if (!isUsefulTerm(term) || !seenTerms.add(term)) {
                continue;
            }
            termFreq.merge(term, 1, Integer::sum);
            bumpCooc(termCooc, term, eng);
        }

        String phrase = normalizePhrase(desc);
        if (phrase != null) {
            phraseFreq.merge(phrase, 1, Integer::sum);
            bumpCooc(phraseCooc, phrase, eng);
        }
    }

    private static void bumpCooc(Map<String, Map<String, Integer>> cooc, String key, List<String> eng) {
        Map<String, Integer> bucket = cooc.computeIfAbsent(key, k -> new HashMap<>());
        for (String token : eng) {
            bucket.merge(token, 1, Integer::sum);
        }
    }

    private static List<String> englishTokens(String path, String operationId) {
        String blob = ((path != null ? path : "") + " " + (operationId != null ? operationId : ""))
                .toLowerCase(Locale.ROOT);
        Matcher m = EN_TOKEN.matcher(blob);
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        while (m.find()) {
            String token = m.group();
            if (STOP_EN.contains(token) || token.endsWith("usingpost") || token.endsWith("usingget")) {
                continue;
            }
            if (seen.add(token)) {
                out.add(token);
            }
            if (out.size() >= 12) {
                break;
            }
        }
        return out;
    }

    private static String joinDesc(String summary, String description) {
        String s = summary != null ? summary.trim() : "";
        String d = description != null ? description.trim() : "";
        if (s.isEmpty()) {
            return d;
        }
        if (d.isEmpty() || s.equals(d)) {
            return s;
        }
        return s + " " + d;
    }

    private static String normalizePhrase(String desc) {
        if (desc == null || desc.isBlank()) {
            return null;
        }
        String clean = desc.replaceAll("[\\s\\u00A0]+", " ")
                .replaceAll("^[\\d\\-]+:?", "")
                .replace("接口描述:", "")
                .replace("接口描述：", "")
                .trim();
        if (clean.contains("对应表名") || clean.indexOf('\n') >= 0) {
            return null;
        }
        int len = clean.codePointCount(0, clean.length());
        if (len < 4 || len > 40 || !CN_TERM.matcher(clean).find()) {
            return null;
        }
        return clean;
    }

    private static boolean isUsefulTerm(String term) {
        if (term == null || term.isBlank() || STOP_CN.contains(term)) {
            return false;
        }
        return !term.startsWith("根据") && !term.endsWith("表名");
    }

    private static boolean isUsefulPhrase(String phrase) {
        if (phrase == null || phrase.isBlank()) {
            return false;
        }
        if (phrase.contains("Jetty") || phrase.contains("调用链") || phrase.contains("Session")) {
            return false;
        }
        return !phrase.contains("对应表名") && !phrase.contains("\n") && !phrase.contains("\r");
    }

    private static String topSynonyms(Map<String, Integer> cooc) {
        return String.join(" ", topSynonymList(cooc));
    }

    private static List<String> topSynonymList(Map<String, Integer> cooc) {
        if (cooc == null || cooc.isEmpty()) {
            return List.of();
        }
        return cooc.entrySet().stream()
                .sorted(Comparator.<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue).reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(MAX_SYNONYMS)
                .map(Map.Entry::getKey)
                .toList();
    }

    private static String yamlKey(String key) {
        if (key == null || key.isBlank()) {
            return "\"\"";
        }
        if (key.chars().anyMatch(ch -> ch > 127) || key.contains(":") || key.contains("#")
                || key.contains(",") || key.contains("\"") || key.contains("'")
                || Character.isWhitespace(key.charAt(0))) {
            return yamlScalar(key);
        }
        return key;
    }

    private static String yamlScalar(String value) {
        if (value == null) {
            return "\"\"";
        }
        if (value.matches("[a-z0-9_]+")) {
            return value;
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
