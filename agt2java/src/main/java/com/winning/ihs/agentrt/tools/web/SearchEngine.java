package com.winning.ihs.agentrt.tools.web;

import java.util.List;

/** 搜索引擎接口 — 聚合搜索引擎各引擎统一实现此接口。 */
public interface SearchEngine {

    /** 引擎标识（如 bing / baidu / so360 / sogou） */
    String name();

    /** 执行搜索，返回最多 count 条结果；失败时返回空列表而非抛异常 */
    List<SearchResult> search(String query, int count);

    /** 当前是否因验证码等原因暂停 */
    boolean isSuspended();
}
