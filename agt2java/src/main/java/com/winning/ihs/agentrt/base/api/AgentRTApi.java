package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.sess.state.SessionStatus;

import java.util.List;
import java.util.Map;

/**
 * 嵌入式 AgentRT API — 宿主应用通过此接口直接调用 AgentRT 的对话能力，无需 HTTP。
 *
 * <p>提供与 ChatController HTTP 端点同等的能力，但以 Java API 形式暴露：
 * <ul>
 *   <li>{@link #registerCallback} — 注册全局状态回调（启动时调用一次）</li>
 *   <li>{@link #promptAsync} — 异步发送 prompt，状态通过回调推送</li>
 *   <li>{@link #abort} — 中止当前 prompt</li>
 *   <li>{@link #getSessionStatus} — 查询会话忙碌/空闲状态</li>
 * </ul></p>
 *
 * <h3>使用方式</h3>
 * <pre>
 * // 1. 启动时注册全局回调
 * &#64;Autowired AgentRTApi api;
 * api.registerCallback(new ChatStateCallback() {
 *     &#64;Override public void onBusy(String sid) { ... }
 *     &#64;Override public void onIdle(String sid) { ... }
 *     &#64;Override public void onError(String sid, String error) { ... }
 * });
 *
 * // 2. 简化调用 — 无需传回调
 * api.promptAsync("ses_001", "请分析数据", null, null);
 *
 * // 3. Per-call 覆盖回调
 * api.promptAsync("ses_002", "请分析数据", null, null, specialCallback);
 * </pre>
 *
 * <p>线程安全：所有方法可从任意线程调用。
 * RequestCtx 和 InstanceContext ThreadLocal 由实现类内部管理。
 * 回调在独立线程上异步触发，不阻塞主流程。</p>
 */
public interface AgentRTApi {

    /**
     * 注册全局状态回调 — 宿主在启动时调用一次。
     *
     * <p>注册后，所有 promptAsync 调用（不带 per-call callback 的）
     * 都将使用此回调推送 busy/idle/error 状态变化。</p>
     *
     * @param callback 状态回调；必须线程安全
     */
    void registerCallback(ChatStateCallback callback);

    // ── promptAsync ──

    /**
     * 异步 prompt（简化版） — 使用全局默认回调推送状态。
     *
     * @param sessionID 会话标识
     * @param content   用户消息文本
     * @param agent     agent 名称（null = 默认）
     * @param modelId   模型 ID（null = 默认）
     */
    void promptAsync(String sessionID, String content, String agent, String modelId);

    /**
     * 异步 prompt（完整版） — per-call 回调覆盖全局默认。
     *
     * @param sessionID       会话标识
     * @param content         用户消息文本
     * @param agent           agent 名称（null = 默认 agent）
     * @param modelId         解析后的模型 ID（null = 默认模型）
     * @param extraSystemPrompt 附加系统提示（null = 无附加）
     * @param workspaceDir    工作目录（null = 使用会话目录或 Instance.directory()）
     * @param userId          用户标识（null = system）
     * @param providerId      LLM provider 标识（null = 从 modelId 解析）
     * @param callback        per-call 状态回调，覆盖全局默认；null 则使用全局默认
     */
    void promptAsync(String sessionID, String content, String agent, String modelId,
                     String extraSystemPrompt, String workspaceDir,
                     String userId, String providerId,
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
     * @param callback        per-call 状态回调，覆盖全局默认；null 则使用全局默认
     */
    void promptAsyncSynthetic(String sessionID, String content, String agent, String modelId,
                              String extraSystemPrompt, String workspaceDir,
                              String userId, String providerId,
                              ChatStateCallback callback);

    /**
     * 异步 synthetic prompt（带 metadata） — 自动化任务等场景。
     */
    void promptAsyncSynthetic(String sessionID, String content, String agent, String modelId,
                              String extraSystemPrompt, String workspaceDir,
                              String userId, String providerId,
                              Map<String, Object> syntheticPartMetadata,
                              ChatStateCallback callback);

    // ── 状态查询 ──

    /**
     * 查询单个会话状态 — 返回 IDLE(空闲) / ACTIVE(忙碌) / ARCHIVED(归档) 等。
     *
     * @param sessionID 会话标识
     * @return 会话状态枚举；sessionID 不存在时返回 null
     */
    SessionStatus getSessionStatus(String sessionID);

    /**
     * 批量查询多个会话状态 — 一条 SQL 查出，避免循环查库。
     *
     * @param sessionIDs 会话标识列表
     * @return sessionID → SessionStatus 的映射；不存在的 sessionID 不会出现在结果中
     */
    Map<String, SessionStatus> getSessionStatuses(List<String> sessionIDs);

    // ── 中止 ──

    /**
     * 中止当前 prompt — 会话转入空闲状态，onIdle 将被调用。
     *
     * @param sessionID 要中止的会话
     */
    void abort(String sessionID);
}
