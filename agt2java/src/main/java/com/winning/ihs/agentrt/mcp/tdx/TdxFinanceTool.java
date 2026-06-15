package com.winning.ihs.agentrt.mcp.tdx;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 通达信金融数据 MCP 工具 — 10 个 @McpTool 方法，对齐 Python 版 server.py。
 */
@Component
public class TdxFinanceTool {

    private static final ObjectMapper OM = new ObjectMapper();

    private static String dump(Object payload) {
        try { return OM.writerWithDefaultPrettyPrinter().writeValueAsString(payload); }
        catch (Exception e) { return payload.toString(); }
    }

    private TdxClient client() { return new TdxClient(); }

    // ===== 1. tdx_api_data =====

    @McpTool(name = "tdx_api_data", description = "调用通达信 TQLEX 内部接口（对应 OpenClaw tdx_api_data）。最常用：entry + code + fixedTag（自动推断 mode）。复杂场景：显式传 mode，或使用 mode=raw + params='[\"000001\",\"yzyq\"]'")
    public String tdxApiData(
            @McpToolParam(description = "TQLEX 入口名称，必填") String entry,
            @McpToolParam(description = "参数模式，不填则自动推断", required = false) String mode,
            @McpToolParam(description = "JSON 数组参数，mode=raw 时使用", required = false) String params,
            @McpToolParam(description = "证券代码", required = false) String code,
            @McpToolParam(description = "固定标签", required = false) String fixedTag,
            @McpToolParam(description = "分支", required = false) String branch,
            @McpToolParam(description = "时间类型", required = false) String timeType,
            @McpToolParam(description = "查询关键词", required = false) String queryKey,
            @McpToolParam(description = "查询类型", required = false) String queryType,
            @McpToolParam(description = "目标代码", required = false) String targetCode,
            @McpToolParam(description = "股票代码", required = false) String stockCode,
            @McpToolParam(description = "行业代码", required = false) String industryCode,
            @McpToolParam(description = "标题", required = false) String title,
            @McpToolParam(description = "扩展字段", required = false) String extra,
            @McpToolParam(description = "扩展字段1", required = false) String extraOne,
            @McpToolParam(description = "扩展字段2", required = false) String extraTwo,
            @McpToolParam(description = "扩展字段3", required = false) String extraThree,
            @McpToolParam(description = "开始日期", required = false) String beginDate,
            @McpToolParam(description = "结束日期", required = false) String endDate,
            @McpToolParam(description = "报告日期", required = false) String reportDate,
            @McpToolParam(description = "排序类型", required = false) String sortType,
            @McpToolParam(description = "类型值", required = false) String typeValue,
            @McpToolParam(description = "点击索引", required = false) String clickIndex,
            @McpToolParam(description = "页号", required = false) String pageNo,
            @McpToolParam(description = "页大小", required = false) String pageSize,
            @McpToolParam(description = "比较标志", required = false) String compareFlag,
            @McpToolParam(description = "日期", required = false) String date,
            @McpToolParam(description = "游标", required = false) String cursor,
            @McpToolParam(description = "API endpoint 覆盖", required = false) String api_endpoint
    ) {
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        fields.put("entry", entry);
        fields.put("mode", (mode != null && !mode.isBlank()) ? mode : null);
        if (params != null && !params.isBlank()) {
            try { fields.put("params", OM.readValue(params, List.class)); }
            catch (Exception e) { fields.put("params", params); }
        }
        putIfPresent(fields, "code", code);
        putIfPresent(fields, "fixedTag", fixedTag);
        putIfPresent(fields, "branch", branch);
        putIfPresent(fields, "timeType", timeType);
        putIfPresent(fields, "queryKey", queryKey);
        putIfPresent(fields, "queryType", queryType);
        putIfPresent(fields, "targetCode", targetCode);
        putIfPresent(fields, "stockCode", stockCode);
        putIfPresent(fields, "industryCode", industryCode);
        putIfPresent(fields, "title", title);
        putIfPresent(fields, "extra", extra);
        putIfPresent(fields, "extraOne", extraOne);
        putIfPresent(fields, "extraTwo", extraTwo);
        putIfPresent(fields, "extraThree", extraThree);
        putIfPresent(fields, "beginDate", beginDate);
        putIfPresent(fields, "endDate", endDate);
        putIfPresent(fields, "reportDate", reportDate);
        putIfPresent(fields, "sortType", sortType);
        putIfPresent(fields, "typeValue", typeValue);
        putIfPresent(fields, "clickIndex", clickIndex);
        putIfPresent(fields, "pageNo", pageNo);
        putIfPresent(fields, "pageSize", pageSize);
        putIfPresent(fields, "compareFlag", compareFlag);
        putIfPresent(fields, "date", date);
        putIfPresent(fields, "cursor", cursor);

        ApiDataResolver.Resolved resolved = ApiDataResolver.resolve(fields);
        Map<String, Object> body = Map.of("Params", resolved.params());
        Map<String, Object> result = client().postEntry(resolved.entry(), body, api_endpoint);
        result.put("mode", resolved.mode());
        result.put("entry", resolved.entry());
        result.put("request", body);
        return dump(result);
    }

    // ===== 2. tdx_quotes =====

    @McpTool(name = "tdx_quotes", description = "查询证券实时行情。setcode: 1=沪市, 0=深市, 2=北交所")
    public String tdxQuotes(
            @McpToolParam(description = "证券代码") String code,
            @McpToolParam(description = "市场代码：1=沪市, 0=深市, 2=北交所") String setcode,
            @McpToolParam(description = "是否有行情信息，默认1", required = false) String hasHQInfo,
            @McpToolParam(description = "是否有扩展信息，默认1", required = false) String hasExtInfo,
            @McpToolParam(description = "买卖盘数量，默认5", required = false) String bspNum,
            @McpToolParam(description = "是否有专业信息，默认0", required = false) String hasProInfo,
            @McpToolParam(description = "是否有计算信息，默认0", required = false) String hasCalcInfo,
            @McpToolParam(description = "是否有财务信息，默认0", required = false) String hasCwInfo,
            @McpToolParam(description = "是否有统计信息，默认0", required = false) String hasStatInfo,
            @McpToolParam(description = "统计参数", required = false) String statParam
    ) {
        String hqInfo = (hasHQInfo != null) ? hasHQInfo : "1";
        String extInfo = (hasExtInfo != null) ? hasExtInfo : "1";
        String proInfo = (hasProInfo != null) ? hasProInfo : "0";
        String calcInfo = (hasCalcInfo != null) ? hasCalcInfo : "0";
        if ("1".equals(calcInfo) && !("1".equals(hqInfo) && "1".equals(extInfo) && "1".equals(proInfo))) {
            return dump(Map.of("ok", false, "error", "hasCalcInfo=1 时 hasHQInfo/hasExtInfo/hasProInfo 必须同时为 1"));
        }
        LinkedHashMap<String, Object> body = new LinkedHashMap<>();
        body.put("Head", Map.of("Target", "0", "CharSet", "UTF8"));
        body.put("Code", code);
        body.put("Setcode", setcode);
        body.put("HasHQInfo", hqInfo);
        body.put("HasExtInfo", extInfo);
        body.put("BspNum", (bspNum != null) ? bspNum : "5");
        body.put("HasProInfo", proInfo);
        body.put("HasCalcInfo", calcInfo);
        body.put("HasCwInfo", (hasCwInfo != null) ? hasCwInfo : "0");
        body.put("HasStatInfo", (hasStatInfo != null) ? hasStatInfo : "0");
        if (statParam != null && !statParam.isBlank()) body.put("StatParam", statParam);
        return dump(client().postEntry("TdxShare.PBHQInfo", body));
    }

    // ===== 3. tdx_kline =====

    @McpTool(name = "tdx_kline", description = "查询 K 线。period: 0=分时, 4=日K；tqFlag: 0=不复权, 11=前复权, 12=后复权")
    public String tdxKline(
            @McpToolParam(description = "证券代码") String code,
            @McpToolParam(description = "市场代码") String setcode,
            @McpToolParam(description = "周期：0=分时, 4=日K，默认0", required = false) String period,
            @McpToolParam(description = "起始序号，默认0", required = false) String startxh,
            @McpToolParam(description = "请求数量，默认100", required = false) String wantNum,
            @McpToolParam(description = "复权标志：0=不复权, 11=前复权, 12=后复权，默认11", required = false) String tqFlag,
            @McpToolParam(description = "是否有附加信息，默认1", required = false) String hasAttachInfo,
            @McpToolParam(description = "是否有流通股本，默认0", required = false) String hasLtgb,
            @McpToolParam(description = "是否有发行价，默认0", required = false) String hasIpoPrice
    ) {
        LinkedHashMap<String, Object> body = new LinkedHashMap<>();
        body.put("Head", Map.of("Target", 0, "CharSet", "UTF8"));
        body.put("Code", code);
        body.put("Setcode", Integer.parseInt(setcode));
        body.put("Period", Integer.parseInt((period != null) ? period : "0"));
        body.put("Startxh", Integer.parseInt((startxh != null) ? startxh : "0"));
        body.put("WantNum", Integer.parseInt((wantNum != null) ? wantNum : "100"));
        body.put("TQFlag", Integer.parseInt((tqFlag != null) ? tqFlag : "11"));
        body.put("MPData", 0);
        body.put("HasAttachInfo", Integer.parseInt((hasAttachInfo != null) ? hasAttachInfo : "1"));
        body.put("HasLtgb", Integer.parseInt((hasLtgb != null) ? hasLtgb : "0"));
        body.put("ForRefresh", 0);
        body.put("HasIpoPrice", Integer.parseInt((hasIpoPrice != null) ? hasIpoPrice : "0"));
        return dump(client().postEntry("TdxShare.PBFXT", body));
    }

    // ===== 4. tdx_screener =====

    @McpTool(name = "tdx_screener", description = "自然语言选股/选板块（问小达）。rang: AG=A股, JJ=基金, ZS=指数, GG-GP=港股")
    public String tdxScreener(
            @McpToolParam(description = "自然语言查询，如'市盈率低于20的A股'") String message,
            @McpToolParam(description = "范围：AG=A股, JJ=基金, ZS=指数, GG-GP=港股，默认AG", required = false) String rang,
            @McpToolParam(description = "页号，默认1", required = false) String pageNo,
            @McpToolParam(description = "页大小，默认10", required = false) String pageSize
    ) {
        List<Map<String, String>> body = List.of(Map.of(
                "message", message,
                "rang", (rang != null) ? rang : "AG",
                "pageNo", (pageNo != null) ? pageNo : "1",
                "pageSize", (pageSize != null) ? pageSize : "10"
        ));
        return dump(client().postEntry("JNLPSE:wendaQuery", body));
    }

    // ===== 5. tdx_lookup_stock =====

    @McpTool(name = "tdx_lookup_stock", description = "根据名称/别名检索证券代码。market_range: AG/HK-GP/HK-JJ/JJ/MG-GP/ZS")
    public String tdxLookupStock(
            @McpToolParam(description = "查询关键词") String query,
            @McpToolParam(description = "市场范围：AG/HK-GP/HK-JJ/JJ/MG-GP/ZS，默认AG", required = false) String market_range
    ) {
        TdxRuntimeConfig cfg = TdxConfig.getInstance();
        if (cfg.apiKey() == null || cfg.apiKey().isBlank()) {
            return dump(Map.of("ok", false, "error", "未配置 TDX_API_KEY"));
        }
        LinkedHashMap<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        if (market_range != null && !market_range.isBlank()) body.put("range", market_range);
        return dump(client().postJson(cfg.ragApiUrl(), body, client().apiHeaders()));
    }

    // ===== 6. tdx_indicator_select =====

    @McpTool(name = "tdx_indicator_select", description = "查询个股/指数/基金指标（市盈率、主营构成等）。message 须含实体+指标")
    public String tdxIndicatorSelect(
            @McpToolParam(description = "查询描述，如'平安银行市盈率'") String message,
            @McpToolParam(description = "范围：AG/JJ/ZS等，默认AG", required = false) String rang
    ) {
        LinkedHashMap<String, Object> body = new LinkedHashMap<>();
        body.put("message", message);
        body.put("rang", (rang != null) ? rang : "AG");
        return dump(client().postEntry("NLPSE:InfoSelectV2", body));
    }

    // ===== 7-10. 问达系列 =====

    @McpTool(name = "wenda_notice_query", description = "查询公司公告")
    public String wendaNoticeQuery(
            @McpToolParam(description = "自然语言查询", required = false) String query,
            @McpToolParam(description = "公司名称", required = false) String name,
            @McpToolParam(description = "证券代码", required = false) String symbol,
            @McpToolParam(description = "开始日期", required = false) String bdate,
            @McpToolParam(description = "结束日期", required = false) String edate,
            @McpToolParam(description = "关键词", required = false) String keywords,
            @McpToolParam(description = "描述", required = false) String desc,
            @McpToolParam(description = "原始查询", required = false) String raw,
            @McpToolParam(description = "额外JSON参数", required = false) String extra_json
    ) {
        return wendaCall(TdxConfig.getInstance().wendaNoticeUrl(),
                query, name, symbol, bdate, edate, keywords, desc, raw, extra_json);
    }

    @McpTool(name = "wenda_report_query", description = "查询券商研报")
    public String wendaReportQuery(
            @McpToolParam(description = "自然语言查询", required = false) String query,
            @McpToolParam(description = "公司名称", required = false) String name,
            @McpToolParam(description = "证券代码", required = false) String symbol,
            @McpToolParam(description = "开始日期", required = false) String bdate,
            @McpToolParam(description = "结束日期", required = false) String edate,
            @McpToolParam(description = "关键词", required = false) String keywords,
            @McpToolParam(description = "描述", required = false) String desc,
            @McpToolParam(description = "原始查询", required = false) String raw,
            @McpToolParam(description = "额外JSON参数", required = false) String extra_json
    ) {
        return wendaCall(TdxConfig.getInstance().wendaReportUrl(),
                query, name, symbol, bdate, edate, keywords, desc, raw, extra_json);
    }

    @McpTool(name = "wenda_news_query", description = "查询资讯/新闻")
    public String wendaNewsQuery(
            @McpToolParam(description = "自然语言查询", required = false) String query,
            @McpToolParam(description = "公司名称", required = false) String name,
            @McpToolParam(description = "证券代码", required = false) String symbol,
            @McpToolParam(description = "开始日期", required = false) String bdate,
            @McpToolParam(description = "结束日期", required = false) String edate,
            @McpToolParam(description = "关键词", required = false) String keywords,
            @McpToolParam(description = "描述", required = false) String desc,
            @McpToolParam(description = "原始查询", required = false) String raw,
            @McpToolParam(description = "额外JSON参数", required = false) String extra_json
    ) {
        return wendaCall(TdxConfig.getInstance().wendaNewsUrl(),
                query, name, symbol, bdate, edate, keywords, desc, raw, extra_json);
    }

    @McpTool(name = "wenda_macro_query", description = "查询宏观/产业数据")
    public String wendaMacroQuery(
            @McpToolParam(description = "自然语言查询", required = false) String query,
            @McpToolParam(description = "公司名称", required = false) String name,
            @McpToolParam(description = "证券代码", required = false) String symbol,
            @McpToolParam(description = "开始日期", required = false) String bdate,
            @McpToolParam(description = "结束日期", required = false) String edate,
            @McpToolParam(description = "关键词", required = false) String keywords,
            @McpToolParam(description = "描述", required = false) String desc,
            @McpToolParam(description = "原始查询", required = false) String raw,
            @McpToolParam(description = "额外JSON参数", required = false) String extra_json
    ) {
        return wendaCall(TdxConfig.getInstance().wendaMacroUrl(),
                query, name, symbol, bdate, edate, keywords, desc, raw, extra_json);
    }

    // ===== 问达内部方法 =====

    private String wendaCall(String apiUrl, String query, String name, String symbol,
                             String bdate, String edate, String keywords, String desc,
                             String raw, String extraJson) {
        LinkedHashMap<String, Object> fields = new LinkedHashMap<>();
        putIfPresent(fields, "query", query);
        putIfPresent(fields, "name", name);
        putIfPresent(fields, "symbol", symbol);
        putIfPresent(fields, "bdate", bdate);
        putIfPresent(fields, "edate", edate);
        putIfPresent(fields, "keywords", keywords);
        putIfPresent(fields, "desc", desc);
        putIfPresent(fields, "raw", raw);
        // 合并 extra_json
        if (extraJson != null && !extraJson.isBlank()) {
            try {
                Map<String, Object> extra = OM.readValue(extraJson, new TypeReference<>() {});
                fields.putAll(extra);
            } catch (Exception e) {
                return dump(Map.of("ok", false, "error", "extra_json 必须是合法 JSON 对象: " + e.getMessage()));
            }
        }
        String normalized = WendaHelper.buildWendaQuery(fields);
        if (normalized.isEmpty()) {
            return dump(Map.of("ok", false, "error", "query 或结构化字段不能全为空"));
        }
        TdxRuntimeConfig cfg = TdxConfig.getInstance();
        if (cfg.wendaAuth() == null || cfg.wendaAuth().isBlank()) {
            return dump(Map.of("ok", false, "error", "未配置 WENDA_TDX_AUTH 或 TDX_AUTH"));
        }
        String url = WendaHelper.buildWendaUrl(apiUrl, normalized);
        return dump(client().getText(url, client().wendaHeaders()));
    }

    // ===== 工具方法 =====

    private void putIfPresent(Map<String, Object> map, String key, String value) {
        if (value != null && !value.isBlank()) map.put(key, value);
    }
}