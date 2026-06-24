package com.winning.ihs.agentrt.base.agtdto;

import com.winning.ihs.agentrt.chat.group.GroupRouting;

import java.util.List;

/**
 * HTTP 层 {@link PromptGroupRouting} → 领域层 {@link GroupRouting}。
 *
 * <p>仅在 Controller 入口使用；消息 part metadata、用户队列等半结构化数据仍用
 * {@link GroupRouting#fromMap(Object)}。
 */
public final class GroupRoutingMapper {

    private GroupRoutingMapper() { }

    public static GroupRouting toDomain(PromptGroupRouting source) {
        if (source == null) {
            return GroupRouting.empty();
        }
        GroupRouting routing = new GroupRouting();
        if (source.getMode() != null) {
            routing.setMode(GroupRouting.Mode.valueOf(source.getMode().name()));
        }
        List<String> seatIds = source.getSeatIds();
        routing.setSeatIds(seatIds != null ? seatIds : List.of());
        routing.setUtteranceKind(source.getUtteranceKind());
        routing.setSlashCommand(source.getSlashCommand());
        if (source.getSource() != null) {
            routing.setSource(source.getSource().name());
        }
        routing.setResolvedBy(source.getResolvedBy());
        return routing;
    }
}
