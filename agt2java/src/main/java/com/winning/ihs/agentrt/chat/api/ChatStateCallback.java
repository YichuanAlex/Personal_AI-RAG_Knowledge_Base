package com.winning.ihs.agentrt.chat.api;

import com.winning.ihs.agentrt.core.interact.InteractRequest;

import java.util.Map;

/**
 * Chat 状态回调接口 — 宿主应用实现此接口，在 promptAsync 调用时传入，
 * 以接收 prompt 生命周期中的状态变化通知。
 *
 * <p>回调在 GlobalBus 广播线程上触发（非调用者线程），实现类必须线程安全。
 * 如需 UI 更新，宿主应在回调内自行 dispatch 到 UI 线程。</p>
 *
 * <h3>核心回调（必须实现）</h3>
 * <ul>
 *   <li>{@link #onPromptStart} — prompt 开始</li>
 *   <li>{@link #onPromptStop} — prompt 结束（正常完成或出错）</li>
 *   <li>{@link #onA2uiForm} — A2UI 表面表单弹出</li>
 *   <li>{@link #onQuestionForm} — 询问表单弹出</li>
 * </ul>
 *
 * <h3>扩展回调（default no-op，按需覆写）</h3>
 * <ul>
 *   <li>{@link #onSessionStatus} — 会话忙碌/空闲状态变化</li>
 *   <li>{@link #onMessageUpdate} — 流式消息片段更新</li>
 * </ul>
 */
public interface ChatStateCallback {

    /**
     * Prompt 开始 — prompt.start 事件广播时触发。
     *
     * @param sessionID 会话标识
     * @param agent     当前使用的 agent 名称（可能为空）
     * @param model     当前使用的模型标识（可能为空）
     */
    void onPromptStart(String sessionID, String agent, String model);

    /**
     * Prompt 结束 — prompt.complete 或 prompt_error 事件广播时触发。
     * error 为 null 表示正常完成，非 null 表示出错。
     *
     * @param sessionID  会话标识
     * @param error      null 表示成功；非 null 为错误信息
     * @param stackTrace null 表示成功；非 null 为堆栈跟踪
     */
    void onPromptStop(String sessionID, String error, String stackTrace);

    /**
     * A2UI 表面表单弹出 — interact.asked 事件且 type="surface" 时触发。
     * 覆盖 await_surface（blocking=true，agent 挂起）和 display_surface（blocking=false，agent 继续）。
     *
     * @param request  InteractRequest，包含 requestID、sessionID、payload（formId/header/data）、surfaceId
     * @param blocking true 为 await_surface（agent 挂起等待回复），false 为 display_surface（agent 继续）
     */
    void onA2uiForm(InteractRequest request, boolean blocking);

    /**
     * 询问表单弹出 — interact.asked 事件且 type="question" 时触发。
     * Agent 挂起等待回复，宿主应调用 {@link AgentRTApi#replyInteract} 或 {@link AgentRTApi#rejectInteract}。
     *
     * @param request InteractRequest，包含 requestID、sessionID、payload（questions/header）
     */
    void onQuestionForm(InteractRequest request);

    /**
     * 会话忙碌/空闲状态变化 — session.status 事件广播时触发。
     * 默认 no-op，按需覆写。
     *
     * @param sessionID 会话标识
     * @param busy      true 表示进入忙碌状态，false 表示空闲
     */
    default void onSessionStatus(String sessionID, boolean busy) {}

    /**
     * 流式消息片段更新 — message.updated / message.part.updated 事件广播时触发。
     * 默认 no-op，按需覆写。
     *
     * @param sessionID   会话标识
     * @param messageType 事件类型："message.updated" 或 "message.part.updated"
     * @param properties  事件载荷，包含 info、part、delta 等字段
     */
    default void onMessageUpdate(String sessionID, String messageType, Map<String, Object> properties) {}
}
