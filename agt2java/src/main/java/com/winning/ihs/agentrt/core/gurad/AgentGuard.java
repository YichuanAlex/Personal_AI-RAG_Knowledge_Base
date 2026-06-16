package com.winning.ihs.agentrt.core.gurad;

/**
 * 护栏统一标记接口。所有护栏类实现此接口以便集中发现与管理。
 */
public interface AgentGuard {

    /** 护栏唯一标识，用于日志与注册。 */
    String guardId();
}
