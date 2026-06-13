package com.winning.ihs.agentrt.find.pipeline;

/**
 * 倒排索引召回模式 — 用于 find 管道 bench 对比与生产配置。
 */
public enum IndexRecallMode {

    /** 不使用倒排，全量文档进入精排 */
    NONE,

    /** token posting 并集 — 扩展 query 后保召回（生产默认） */
    UNION,

    /** token posting 交集 — 严格匹配，扩展 token 场景易误杀 */
    INTERSECT
}
