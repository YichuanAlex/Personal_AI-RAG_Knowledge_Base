package com.winning.ihs.agentrt.base.api;

/**
 * Chat 状态回调接口 — 宿主应用实现此接口，通过 {@link AgentRTApi#registerCallback} 注册，
 * 接收会话忙碌/空闲状态变化通知。
 *
 * <p>回调在独立线程 {@code agentrt-callback} 上异步触发（非 GlobalBus 广播线程），
 * 不会阻塞 MainLoopRunner、SessionStateTracker 等主流程。
 * 如需 UI 更新，宿主应在回调内自行 dispatch 到 UI 线程。</p>
 *
 * <h3>回调时序</h3>
 * <ul>
 *   <li>正常完成：{@link #onBusy} → {@link #onIdle}</li>
 *   <li>异常终止：{@link #onBusy} → {@link #onError} → {@link #onIdle}</li>
 *   <li>中止（abort）：{@link #onBusy} → {@link #onIdle}</li>
 * </ul>
 *
 * <p>异常场景中 onError 和 onIdle 都会触发：onError 表示出错详情，onIdle 表示会话回到空闲状态。</p>
 */
public interface ChatStateCallback {

    /**
     * 会话进入忙碌状态 — 正在执行推理，不能发新 prompt。
     *
     * @param sessionID 会话标识
     */
    void onBusy(String sessionID);

    /**
     * 会话进入空闲状态 — 推理完成（正常或中止），可以发新 prompt。
     *
     * @param sessionID 会话标识
     */
    void onIdle(String sessionID);

    /**
     * 会话出错 — 推理异常终止。
     * onError 之后一定会触发 onIdle（会话回到空闲状态）。
     *
     * @param sessionID 会话标识
     * @param error     错误信息
     */
    void onError(String sessionID, String error);
}
