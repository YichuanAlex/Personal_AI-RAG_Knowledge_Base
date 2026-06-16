package com.winning.ihs.agentrt.chat.plugin;

/** Turn 扩展生命周期挂载点 */
public enum TurnPhase {
    /** LLM 首轮 stream 之前：可注入 preflight 工具结果 */
    PREFLIGHT,
    /** 工具执行完毕、下一轮 stream 之前 */
    AFTER_TOOL_CALLS,
    /** 模型无 tool-call、即将 end-turn 之前 */
    BEFORE_END_TURN,
    /** SessionProcessor 返回后、持久化之前 */
    POST_TURN
}
