package com.winning.ihs.agentrt.asset.policy;

import java.util.List;

/** allow/deny/ask 三段式策略的公共接口。 */
public interface ListPolicy {

    List<String> getAllow();

    List<String> getDeny();

    List<String> getAsk();
}
