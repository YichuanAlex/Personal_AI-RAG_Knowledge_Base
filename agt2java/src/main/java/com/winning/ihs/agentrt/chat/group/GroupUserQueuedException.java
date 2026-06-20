package com.winning.ihs.agentrt.chat.group;

/**
 * 用户消息已入群组队列（成员发言中不打断主循环）。
 */
public class GroupUserQueuedException extends RuntimeException {

    private final int depth;

    public GroupUserQueuedException(int depth) {
        super("GROUP_USER_QUEUED");
        this.depth = depth;
    }

    public int getDepth() {
        return depth;
    }
}
