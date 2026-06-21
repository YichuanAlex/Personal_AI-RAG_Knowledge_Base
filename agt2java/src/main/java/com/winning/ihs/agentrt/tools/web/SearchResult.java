package com.winning.ihs.agentrt.tools.web;

/** 搜索结果 POJO — 聚合搜索引擎各引擎统一返回此结构。 */
public class SearchResult {

    private String title;
    private String url;
    private String snippet;
    private String source;

    public SearchResult() {}

    public SearchResult(String title, String url, String snippet, String source) {
        this.title = title != null ? title : "";
        this.url = url != null ? url : "";
        this.snippet = snippet != null ? snippet : "";
        this.source = source != null ? source : "";
    }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    /** 永不返回 null — 构造时已兜底为空字符串 */
    public String getSnippet() { return snippet != null ? snippet : ""; }
    public void setSnippet(String snippet) { this.snippet = snippet; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
}
