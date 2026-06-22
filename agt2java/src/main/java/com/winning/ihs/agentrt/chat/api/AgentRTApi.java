package com.winning.ihs.agentrt.chat.api;

import java.util.Map;

/**
 * 嵌入式 AgentRT API — 宿主应用通过此接口直接调用 AgentRT 的对话能力，无需 HTTP。
 *
 * <p>提供与 ChatController HTTP 端点同等的能力，但以 Java API 形式暴露：
 * <ul>
 *   <li>{@link #promptAsync} — 异步发送 prompt，通过 {@link ChatStateCallback} 推送状态变化</li>
 *   <li>{@link #replyInteract} / {@link #rejectInteract} — 回复/拒绝 A2UI 交互请求</li>
 *   <li>{@link #abort} — 中止当前 prompt</li>
 * </ul></p>
 *
 * <h3>使用方式</h3>
 * <pre>
 * // Spring 注入
 * &#64;Autowired AgentRTApi api;
 * api.promptAsync("ses_001", "请分析数据", null, null, callback);
 *
 * // 静态引用（Spring 上下文初始化后可用）
 * AgentRTApiImpl.INSTANCE.promptAsync(...);
 * </pre>
 *
 * <p>线程安全：所有方法可从任意线程调用。
 * RequestCtx 和 InstanceContext ThreadLocal 由实现类内部管理。</p>
 */
public interface AgentRTApi {

    /**
     * 异步 prompt（fire-and-forget） — 所有状态通过 callback 推送。
     *
     * <p>在启动 prompt 前注册 GlobalBus/Bus 监听器，prompt 完成/出错后自动清理。
     * Prompt 在独立 executor 线程上执行；调用者无返回值。
     * 所有状态变化通过 callback 推送，callback 在 GlobalBus 广播线程上触发。</p>
     *
     * @param sessionID       会话标识（必须已存在或已创建）
     * @param content         用户消息文本
     * @param agent           agent 名称（null = 默认 agent）
     * @param modelId         解析后的模型 ID（null = 默认模型；格式："providerId/modelKey"）
     * @param extraSystemPrompt 附加系统提示（null = 无附加）
     * @param workspaceDir    工作目录（null = 使用会话目录或 Instance.directory()）
     * @param userId          用户标识（null = system）
     * @param providerId      LLM provider 标识（null = 从 modelId 解析）
     * @param callback        状态回调；必须线程安全
     */
    void promptAsync(String sessionID, String content, String agent, String modelId,
                     String extraSystemPrompt, String workspaceDir,
                     String userId, String providerId,
                     ChatStateCallback callback);

    /**
     * 简化异步 prompt — userId/providerId/workspaceDir/extraSystemPrompt 使用默认值。
     *
     * @param sessionID 会话标识
     * @param content   用户消息文本
     * @param agent     agent 名称（null = 默认）
     * @param modelId   模型 ID（null = 默认）
     * @param callback  状态回调
     */
    void promptAsync(String sessionID, String content, String agent, String modelId,
                     ChatStateCallback callback);

    /**
     * 异步 synthetic prompt — 隐藏用户文本，用于后台执行（如 todo 推进）。
     * 模型可看到输入文本，但不在会话区展示为用户消息气泡。
     *
     * @param sessionID       会话标识
     * @param content         隐藏的用户消息文本
     * @param agent           agent 名称（null = 默认）
     * @param modelId         模型 ID（null = 默认）
     * @param extraSystemPrompt 附加系统提示（null = 无附加）
     * @param workspaceDir    工作目录（null = 默认）
     * @param userId          用户标识（null = system）
     * @param providerId      provider 标识（null = 从 modelId 解析）
     * @param callback        状态回调
     */
    void promptAsyncSynthetic(String sessionID, String content, String agent, String modelId,
                              String extraSystemPrompt, String workspaceDir,
                              String userId, String providerId,
                              ChatStateCallback callback);

    /**
     * 回复交互请求 — agent 恢复执行。
     *
     * @param requestID  requestID（来自 onA2uiForm/onQuestionForm 回调中的 InteractRequest）
     * @param replyData  回复数据。surface: {answers: {...}}；question: {answers: [[...]]}
     * @return true 表示回复被接受；false 表示请求已被处理或不存在
     */
    boolean replyInteract(String requestID, Map<String, Object> replyData);

    /**
     * 拒绝交互请求 — agent 恢复但收到拒绝信号。
     *
     * @param requestID requestID（来自 onA2uiForm/onQuestionForm 回调）
     * @return true 表示拒绝被接受；false 表示请求已被处理或不存在
     */
    boolean rejectInteract(String requestID);

    /**
     * 中止当前 prompt — 会话转入空闲状态，onPromptStop 将被调用（error 包含中止信息）。
     *
     * @param sessionID 要中止的会话
     */
    void abort(String sessionID);
}
