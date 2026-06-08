package com.winning.ihs.agentrt.chat.compact;

/**
    * 压缩管道入口类型枚举 — 定义三种不同的压缩触发入口
    * <p>
    * 不同入口选择不同的执行路径和阈值比例：
    * - PRE_CHECK (入口A): Turn 开始前预检查，从 L1 开始逐层试探
    * - POST_CHECK (入口B): Turn 完成后后检查，从 L1 开始逐层试探
    * - PTL_ERROR (入口C): API 报 PTL 超限错误驱动，跳过 L1–L4，直接跳 L5
 */
public enum EntryPoint {

    /** 入口A: Turn 开始前预检查 */
    PRE_CHECK,

    /** 入口B: Turn 完成后后检查 */
    POST_CHECK,

    /** 入口C: API 报 PTL 超限错误驱动 */
    PTL_ERROR
}