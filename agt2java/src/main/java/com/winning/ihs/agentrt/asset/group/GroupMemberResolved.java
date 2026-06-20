package com.winning.ihs.agentrt.asset.group;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

/** 群组成员解析结果：底层 AgentInfo + 执行 agent 名。 */
public class GroupMemberResolved {

    private final AgentInfo agent;
    private final String executorAgentName;

    public GroupMemberResolved(AgentInfo agent, String executorAgentName) {
        this.agent = agent;
        this.executorAgentName = executorAgentName;
    }

    public AgentInfo agent() { return agent; }

    public String executorAgentName() { return executorAgentName; }
}
