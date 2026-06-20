package com.winning.ihs.agentrt.asset.builtin;

import com.winning.ihs.agentrt.asset.agent.Agent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 内置智能体默认配置组装 — mirrors TS AgentDefaults.buildMap() 1:1。
 *
 * <p>各智能体定义已拆分为独立类（BuildAgent/PlanAgent/AskAgent 等），
 * 每个 {@code XxxAgent.build()} 返回完整运行时 {@link Agent}。
 */
public class AgentDefaults {

    /** 构建内置智能体运行时映射 — 对应 TS AgentDefaults.buildMap() */
    public static Map<String, Agent> buildMap() {
        Map<String, Agent> map = new LinkedHashMap<>();

        map.put("build", BuildAgent.build());
        map.put("plan", PlanAgent.build());
        map.put("ask", AskAgent.build());
        map.put("general", GeneralAgent.build());
        map.put("explore", ExploreAgent.build());
        map.put("compaction", CompactionAgent.build());
        map.put("title", TitleAgent.build());
        map.put("summary", SummaryAgent.build());

        return map;
    }
}
