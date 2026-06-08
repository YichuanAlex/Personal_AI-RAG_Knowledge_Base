package com.winning.ihs.agentrt.chat.loop;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
    * 父子会话层级管理 — 跟踪主智能体与子智能体之间的会话关系
    * 用途：
    * 1. 中止信号级联传播 — 主会话 abort 时，递归中止所有子会话
    * 2. 嵌套深度计算 — 通过 getParent 链计算当前 depth
    * 3. 资源清理 — 子任务完成后注销关系
 */
public class SessionHierarchy {

    public static final SessionHierarchy INSTANCE = new SessionHierarchy();

    /** 父会话 → 直接子会话集合 */
    private final ConcurrentHashMap<String, Set<String>> parentToChildren = new ConcurrentHashMap<>();

    /** 子会话 → 父会话 */
    private final ConcurrentHashMap<String, String> childToParent = new ConcurrentHashMap<>();

    /**
        * 注册父子会话关系
        * @param parentSessionId 父会话 ID（主智能体）
        * @param childSessionId  子会话 ID（子智能体）
     */
    public void register(String parentSessionId, String childSessionId) {
        if (parentSessionId == null || childSessionId == null) return;
        parentToChildren.computeIfAbsent(parentSessionId, k -> ConcurrentHashMap.newKeySet()).add(childSessionId);
        childToParent.put(childSessionId, parentSessionId);
    }

    /**
        * 注销会话关系（子任务完成时调用）
        * 同时清除该会话作为父和作为子的关系
     */
    public void unregister(String sessionId) {
        if (sessionId == null) return;
        // 清除作为子的关系
        String parent = childToParent.remove(sessionId);
        if (parent != null) {
            Set<String> siblings = parentToChildren.get(parent);
            if (siblings != null) {
                siblings.remove(sessionId);
                if (siblings.isEmpty()) parentToChildren.remove(parent);
            }
        }
        // 清除作为父的关系（正常情况下子任务应已自行 unregister）
        Set<String> children = parentToChildren.remove(sessionId);
        if (children != null) {
            for (String child : children) {
                childToParent.remove(child);
            }
        }
    }

    /** 获取直接子会话集合 */
    public Set<String> getChildren(String sessionId) {
        Set<String> children = parentToChildren.get(sessionId);
        return children != null ? Collections.unmodifiableSet(children) : Collections.emptySet();
    }

    /**
        * 递归获取所有后代会话（包含子、孙、曾孙...）
        * 用于级联中止场景
     */
    public Set<String> getAllDescendants(String sessionId) {
        Set<String> result = new HashSet<>();
        collectDescendants(sessionId, result);
        return result;
    }

    private void collectDescendants(String sessionId, Set<String> collected) {
        Set<String> children = parentToChildren.get(sessionId);
        if (children == null) return;
        for (String child : children) {
            if (collected.add(child)) {
                collectDescendants(child, collected);
            }
        }
    }

    /** 获取父会话 ID，无父则返回 null */
    public String getParent(String sessionId) {
        return childToParent.get(sessionId);
    }

    /**
        * 计算会话的嵌套深度
        * 顶层会话 depth=0，每向下一层 depth+1
     */
    public int getDepth(String sessionId) {
        int depth = 0;
        String current = sessionId;
        while (current != null) {
            String parent = childToParent.get(current);
            if (parent == null) break;
            depth++;
            current = parent;
        }
        return depth;
    }

    /** 清除所有关系（仅测试用） */
    public void clear() {
        parentToChildren.clear();
        childToParent.clear();
    }
}
