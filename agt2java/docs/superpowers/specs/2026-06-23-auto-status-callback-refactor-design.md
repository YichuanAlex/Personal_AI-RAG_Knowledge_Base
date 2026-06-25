---
name: auto-status-callback-refactor
description: 将 AUTO_STATUS 对接从 MdtAutoFlowCallback(ChatStateCallback 扩展方法)迁移到 AutoFlowStatusCallback(仅使用 onBusy/onIdle/onError 三个标准方法)，并更新 embedded-chat-api.md
metadata:
  type: project
---

# AUTO_STATUS Callback Refactor Design

## 背景

`MdtAutoFlowCallback` 实现了 `ChatStateCallback` 接口但使用了 4 个不在接口中的扩展方法（`onPromptStart`, `onA2uiForm`, `onQuestionForm`, `onPromptStop`）。当前 `AgentRTApiImpl` 的永久监听器只分发标准三方法（`onBusy/onIdle/onError`），导致扩展方法未被调用——`onPromptStop` 断点从未命中。

## 决策

**简化为 3 个标准回调方法 → 3 个 AUTO_STATUS 值**，放弃扩展方法路线：

| ChatStateCallback 方法 | AUTO_STATUS | 常量 | 值 |
|---|---|---|---|
| `onBusy(sessionID)` | RUNNING | AUTO_STATUS_RUNNING | 1 |
| `onError(sessionID, error)` | FAILED | AUTO_STATUS_FAILED | 4 |
| `onIdle(sessionID)` | COMPLETED | AUTO_STATUS_COMPLETED | 3 |

## 核心时序保护

按 ChatStateCallback 契约，异常场景回调顺序为 **onBusy → onError → onIdle**。

**问题**：如果 `onIdle` 无条件写 COMPLETED，会把先写的 FAILED 覆盖。

**解决**：`onIdle` **仅在当前 AUTO_STATUS == 1 (RUNNING) 时写入 COMPLETED**，否则跳过。

| 场景 | 回调序列 | 最终状态 | 逻辑 |
|---|---|---|---|
| 正常完成 | onBusy → onIdle | COMPLETED(3) | onIdle: 当前=1 → 写 3 ✅ |
| 异常终止 | onBusy → onError → onIdle | FAILED(4) | onError 写 4，onIdle: 当前≠1 → 跳过 ✅ |
| 手动中止 | onBusy → onIdle | COMPLETED(3) | onIdle: 当前=1 → 写 3 ✅（简化映射，中止=完成） |

## 变更清单

### 新建：`AutoFlowStatusCallback.java`

位置：`com.winning.ihs.mdt.service` 包（与 `AutoFlowStatusPushService` 同包）

```java
@Component
public class AutoFlowStatusCallback implements ChatStateCallback {

    @Autowired MdtChatRecordRepository chatRecordRepo;
    @Autowired MdtApplicationRepository applicationRepo;
    @Autowired AutoFlowStatusPushService pushService;
    @Autowired AgentRTApi agentRTApi;

    @PostConstruct
    public void init() {
        agentRTApi.registerCallback(this);
    }

    @Override
    public void onBusy(String sessionID) {
        updateAutoStatus(sessionID, AutoFlowConstants.AUTO_STATUS_RUNNING);
    }

    @Override
    public void onError(String sessionID, String error) {
        updateAutoStatus(sessionID, AutoFlowConstants.AUTO_STATUS_FAILED);
    }

    @Override
    public void onIdle(String sessionID) {
        // 仅在当前状态为 RUNNING 时写入 COMPLETED
        // 防止覆盖 onError 先写的 FAILED
        MdtChatRecordPO record = chatRecordRepo
            .findFirstBySessionIdOrderByModifyAtDesc(sessionID).orElse(null);
        if (record == null) return;
        if (record.getAutoStatus() != null
                && record.getAutoStatus() == AutoFlowConstants.AUTO_STATUS_RUNNING) {
            record.setAutoStatus(AutoFlowConstants.AUTO_STATUS_COMPLETED);
            record.setModifyAt(LocalDateTime.now());
            record.setModifierBy(resolveModifierBy(record.getDoctorId()));
            chatRecordRepo.save(record);
            pushService.pushStatusChange(record.getApplicationId(),
                AutoFlowConstants.AUTO_STATUS_COMPLETED);
        }
    }

    private void updateAutoStatus(String sessionID, Integer autoStatus) {
        // 同原 MdtAutoFlowCallback.updateAutoStatus 逻辑
    }

    private Long resolveModifierBy(Long fallbackDoctorId) {
        // 同原逻辑
    }
}
```

### 删除

- `MdtAutoFlowCallback.java`（`com.winning.ihs.mdt.callback` 包）
- `callback` 目录（删除后为空）

### 修改：`MDTAutoFlowSchedulingServiceImpl.java`

1. 移除 `MdtAutoFlowCallback mdtAutoFlowCallback` 字段和构造器参数
2. `agentRTApi.promptAsync(...)` 调用不再传 per-call callback（改为传 `null`，使用全局默认 `AutoFlowStatusCallback`）

修改前后对比：
```java
// 修改前
agentRTApi.promptAsync(sessionId, promptContent, "mdtms", null, mdtAutoFlowCallback);

// 修改后
agentRTApi.promptAsync(sessionId, promptContent, "mdtms", null);
```

### 更新：`embedded-chat-api.md`

新增 §11 "宿主业务状态对接示例" 章节，展示如何用标准三回调方法映射业务级状态字段：

- 示例场景：MDT AUTO_STATUS 对接
- 映射表：onBusy→RUNNING, onError→FAILED, onIdle→COMPLETED
- 时序保护：onIdle 的条件写入模式
- 注册方式：registerCallback 设置为全局默认

## 不变的部分

- `ChatStateCallback` 接口（onBusy/onIdle/onError 三方法）
- `AgentRTApi` 接口
- `AgentRTApiImpl` 实现
- `AutoFlowStatusPushService` — SSE 推送逻辑不变
- `AutoFlowConstants` — 状态常量定义不变
- `interact_request` SSE 推送 — 不在本设计范围（原 `onA2uiForm/onQuestionForm` 的 SSE 推送需要单独处理，不在此次重构中）

## 相关规格

- [[auto-flow-sse-push]] — SSE 推送通道
- [[mdt-state-machine]] — MDT 状态流转
