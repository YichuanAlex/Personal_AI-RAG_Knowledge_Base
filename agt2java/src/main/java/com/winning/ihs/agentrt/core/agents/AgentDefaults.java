package com.winning.ihs.agentrt.core.agents;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 内置智能体默认配置组装 — mirrors TS AgentDefaults.buildMap() 1:1。
 *
 * 各智能体定义已拆分为独立类（BuildAgent/PlanAgent/AskAgent 等），
 * 每个 XxxAgent.build() 显式声明全部字段（tools/mcp/skills/a2ui 等），
 * 本类仅负责组装，不再做默认策略回填。
 * 语言切换由 AgentRTProp.language 控制。
 */
public class AgentDefaults {

    /** 构建内置智能体默认配置映射 — 对应 TS AgentDefaults.buildMap()
     * @return 包含8个内置智能体名称→AgentInfo 的映射 */
    public static Map<String, AgentInfo> buildMap() {
        Map<String, AgentInfo> map = new LinkedHashMap<>(); // 有序映射，保持智能体注册顺序

        map.put("build", BuildAgent.build()); // 构建智能体（默认主智能体）
        map.put("plan", PlanAgent.build()); // 规划智能体
        map.put("ask", AskAgent.build()); // 问答智能体
        map.put("general", GeneralAgent.build()); // 通用子智能体
        map.put("explore", ExploreAgent.build()); // 探索子智能体
        map.put("compaction", CompactionAgent.build()); // 对话压缩智能体（内部隐藏）
        map.put("title", TitleAgent.build()); // 标题生成智能体（内部隐藏）
        map.put("summary", SummaryAgent.build()); // 摘要智能体（内部隐藏）

        return map;
    }
}