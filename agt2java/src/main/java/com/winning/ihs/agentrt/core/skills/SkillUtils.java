package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
    * 技能模块公共工具方法 — 消除跨类代码重复
    * <p>
    * 当前提供的共享方法：
    * <ul>
    * <li>{@link #esc} — XML 特殊字符转义（SkillFmt / SkillMDInjector 共用）</li>
    * <li>{@link #getConnectedMcpNames} — 获取已连接的 MCP 服务名称集合（SkillService / DependSkillChecker 共用）</li>
    * </ul>
    * <p>
    * 工具类不可实例化（private 构造 + final）
 */
public final class SkillUtils {

    /** 私有构造 — 工具类禁止实例化 */
    private SkillUtils() {}

    /**
        * XML 特殊字符转义 — 防止技能内容中的特殊字符破坏 XML 结构
        * 转义 &amp;、&lt;、&gt;、&quot; 四个字符
        * @param text 待转义文本
        * @return 转义后的文本；null 输入返回空字符串
     */
    public static String esc(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    /**
        * 获取当前已连接的 MCP 服务名称集合
        * 通过 McpClientService 全局单例查询其 statusMap，过滤 status="connected" 的条目
        * @return 已连接的 MCP 服务名称集合；McpClientService 未初始化时返回空集合
     */
    public static Set<String> getConnectedMcpNames() {
        if (McpClientService.INSTANCE == null) return Set.of();
        return McpClientService.INSTANCE.getStatusMap().entrySet().stream()
                .filter(e -> "connected".equals(e.getValue()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }
}
