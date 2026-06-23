# AgentRT 嵌入式 Chat API 宿主对接指南

> 包路径：`com.winning.ihs.agentrt.chat.api`
> 核心类：`AgentRTApi`（接口）、`ChatStateCallback`（回调接口）、`SessionStatus`（状态枚举）

---

## 1. 快速上手

### 1.1 Spring 注入方式

```java
@Autowired
private AgentRTApi agentRTApi;
```

### 1.2 静态引用方式（Spring 上下文初始化后可用）

```java
AgentRTApiImpl.INSTANCE.promptAsync(...);
```

---

## 2. 回调对接

### 2.1 ChatStateCallback 接口

宿主实现此接口，接收会话状态变化通知：

```java
public interface ChatStateCallback {
    void onBusy(String sessionID);   // 会话进入忙碌 — 正在推理，不能发新 prompt
    void onIdle(String sessionID);   // 会话进入空闲 — 推理完成，可以发新 prompt
    void onError(String sessionID, String error); // 会话出错 — 推理异常终止
}
```

### 2.2 注册回调

启动时调用一次，设置全局默认回调：

```java
agentRTApi.registerCallback(new ChatStateCallback() {
    @Override
    public void onBusy(String sessionID) {
        // 标记 UI 会话为忙碌状态（禁用输入框、显示加载动画等）
        log.info("Session {} is busy", sessionID);
    }

    @Override
    public void onIdle(String sessionID) {
        // 标记 UI 会话为空闲状态（恢复输入框、停止加载动画等）
        log.info("Session {} is idle, can accept new prompt", sessionID);
    }

    @Override
    public void onError(String sessionID, String error) {
        // 展示错误提示
        log.error("Session {} error: {}", sessionID, error);
        // 注意：onError 之后一定会触发 onIdle，无需在 onError 中恢复 UI 状态
    }
});
```

### 2.3 回调时序

| 场景 | 回调顺序 |
|---|---|
| 正常完成 | `onBusy` → `onIdle` |
| 异常终止 | `onBusy` → `onError` → `onIdle` |
| 手动中止（abort） | `onBusy` → `onIdle` |

> **重要**：异常场景中 `onError` 和 `onIdle` 都会触发。`onError` 表示出错详情，`onIdle` 表示会话回到空闲状态。宿主应在 `onIdle` 中恢复 UI 状态，而非在 `onError` 中。

### 2.4 Per-call 回调覆盖

每次 `promptAsync` 可传入专属回调，覆盖全局默认：

```java
// 该次调用使用 specialCallback，而非全局默认
agentRTApi.promptAsync("ses_002", "请分析数据", null, null,
    null, null, null, null, specialCallback);
```

- Per-call 回调在 `onIdle` 或 `onError` 触发后自动移除
- 回查找优先级：per-call > 全局默认

### 2.5 线程安全说明

| 特性 | 说明 |
|---|---|
| 回调线程 | `agentrt-callback`（独立 daemon 线程），**非 UI 线程** |
| 不阻塞主流程 | 永久监听器在 GlobalBus 广播线程仅做轻量提取（< 1ms），回调提交到独立线程池异步执行 |
| UI dispatch | 回调在非 UI 线程触发，宿主需自行 dispatch 到 UI 线程（如 SwingUtilities.invokeLater / Platform.runLater） |
| 回调异常隔离 | 单次回调异常不影响后续回调和其他会话 |

---

## 3. 发送 Prompt

### 3.1 简化调用（推荐）

使用全局默认回调，无需每次传 callback：

```java
agentRTApi.promptAsync("ses_001", "请分析数据", null, null);
```

参数说明：

| 参数 | 类型 | 说明 |
|---|---|---|
| `sessionID` | String | 会话标识（必须已存在） |
| `content` | String | 用户消息文本 |
| `agent` | String | agent 名称，`null` = 默认 agent |
| `modelId` | String | 模型 ID，`null` = 默认模型 |

### 3.2 完整参数调用

```java
agentRTApi.promptAsync("ses_001", "请分析数据", "build", "glm-5.1",
    "请使用中文回答", "/workspace/project1",   // extraSystemPrompt, workspaceDir
    "user_zhang", "wxp-dashscope",              // userId, providerId
    myCallback);                                // per-call 回调覆盖
```

完整参数说明：

| 参数 | 类型 | 说明 |
|---|---|---|
| `sessionID` | String | 会话标识 |
| `content` | String | 用户消息文本 |
| `agent` | String | agent 名称（`null` = 默认 agent） |
| `modelId` | String | 模型 ID，格式 `"providerId/modelKey"`（`null` = 默认模型） |
| `extraSystemPrompt` | String | 附加系统提示（`null` = 无附加） |
| `workspaceDir` | String | 工作目录（`null` = 使用会话目录或 Instance.directory()） |
| `userId` | String | 用户标识（`null` = system） |
| `providerId` | String | LLM provider 标识（`null` = 从 modelId 解析） |
| `callback` | ChatStateCallback | per-call 回调（`null` = 使用全局默认） |

### 3.3 Synthetic Prompt（隐藏用户文本）

用于后台执行（如 todo 推进），模型可见输入文本但不在会话区显示用户消息气泡：

```java
agentRTApi.promptAsyncSynthetic("ses_001", "执行待办任务", "build", "glm-5.1",
    null, null, null, null, myCallback);
```

---

## 4. 状态查询

### 4.1 SessionStatus 枚举

| 枚举值 | Code | Label | 含义 |
|---|---|---|---|
| `IDLE` | 0 | "idle" | 空闲 — 未在推理，可发新 prompt |
| `ACTIVE` | 1 | "active" | 活跃 — 正在推理，不能发新 prompt |
| `PAUSED` | 2 | "paused" | 暂停（暂未使用） |
| `COMPLETED` | 3 | "completed" | 已完成（暂未使用） |
| `ERROR` | 4 | "error" | 错误（暂未使用） |
| `ARCHIVED` | 5 | "archived" | 已归档 |

> 实际使用中主要遇到 `IDLE(0)`、`ACTIVE(1)`、`ARCHIVED(5)` 三种状态。

### 4.2 查询单个会话状态

```java
SessionStatus status = agentRTApi.getSessionStatus("ses_001");

if (status == SessionStatus.ACTIVE) {
    // 会话正在推理，不能发新 prompt
} else if (status == SessionStatus.IDLE) {
    // 会话空闲，可以发新 prompt
} else if (status == SessionStatus.ARCHIVED) {
    // 会话已归档
} else if (status == null) {
    // sessionID 不存在
}
```

返回值：

| 返回值 | 含义 |
|---|---|
| `SessionStatus.IDLE` | 空闲，可发新 prompt |
| `SessionStatus.ACTIVE` | 活跃/忙碌，不能发新 prompt |
| `SessionStatus.ARCHIVED` | 已归档 |
| `null` | sessionID 不存在 |

### 4.3 批量查询多个会话状态

一条 SQL 查出，避免循环查库：

```java
Map<String, SessionStatus> statuses = agentRTApi.getSessionStatuses(
    List.of("ses_001", "ses_002", "ses_003"));

// 结果示例：
// {"ses_001": IDLE, "ses_003": ACTIVE}
// ses_002 不存在则不出现在结果中

for (Map.Entry<String, SessionStatus> e : statuses.entrySet()) {
    String sid = e.getKey();
    SessionStatus s = e.getValue();
    // 处理每个会话状态...
}
```

返回值：

- 类型：`Map<String, SessionStatus>`
- 不存在的 sessionID 不会出现在结果中
- 空列表传入返回空 Map

---

## 5. 中止推理

```java
agentRTApi.abort("ses_001");
```

中止后：
- 会话转入空闲状态
- `onIdle` 回调将被触发
- 已生成的推理内容会保留

---

## 6. 回调与数据库状态的一致性

数据库 `agentrt_session.status` 字段与回调状态完全对应：

| 回调 | 数据库 status | 内存 SessionStateTracker | 含义 |
|---|---|---|---|
| `onBusy` | 1 (ACTIVE) | busy=true | 正在推理 |
| `onIdle` | 0 (IDLE) | removed | 空闲 |
| — | 5 (ARCHIVED) | — | 已归档 |

状态变更同步链路（四层对齐）：

```
推理开始 → SessionStateTracker.start()
  ├─ 内存：sessionStates.put(sid, busy=true)
  ├─ 数据库：Session.status = 1 (ACTIVE)
  ├─ SSE：GlobalBus.emit("session.status", {type:"busy"})
  └─ 回调：ChatStateCallback.onBusy(sid)

推理结束 → SessionStateTracker.finish()
  ├─ 内存：sessionStates.remove(sid)
  ├─ 数据库：Session.status = 0 (IDLE)
  ├─ SSE：GlobalBus.emit("session.status", {type:"idle"})
  └─ 回调：ChatStateCallback.onIdle(sid)
```

宿主既可通过回调实时感知状态变化，也可通过 `getSessionStatus/getSessionStatuses` 随时查询持久化状态。

---

## 7. 完整对接示例

```java
@Component
public class MyHostIntegration {

    @Autowired
    private AgentRTApi agentRTApi;

    /** 启动时注册全局回调 */
    @PostConstruct
    public void init() {
        agentRTApi.registerCallback(new ChatStateCallback() {
            @Override
            public void onBusy(String sessionID) {
                // dispatch 到 UI 线程更新界面
                uiDispatcher(() -> showLoading(sessionID));
            }

            @Override
            public void onIdle(String sessionID) {
                uiDispatcher(() -> hideLoading(sessionID));
            }

            @Override
            public void onError(String sessionID, String error) {
                uiDispatcher(() -> showError(sessionID, error));
                // onIdle 紧随触发，会在 hideLoading 中恢复状态
            }
        });
    }

    /** 发送 prompt — 使用全局默认回调 */
    public void sendPrompt(String sessionID, String content) {
        // 先检查状态
        SessionStatus status = agentRTApi.getSessionStatus(sessionID);
        if (status == SessionStatus.ACTIVE) {
            log.warn("Session {} is busy, cannot send new prompt", sessionID);
            return;
        }
        if (status == null) {
            log.error("Session {} does not exist", sessionID);
            return;
        }
        agentRTApi.promptAsync(sessionID, content, null, null);
    }

    /** 批量检查多个会话状态 */
    public void refreshSessionStatuses(List<String> sessionIDs) {
        Map<String, SessionStatus> statuses = agentRTApi.getSessionStatuses(sessionIDs);
        statuses.forEach((sid, s) -> {
            if (s == SessionStatus.ACTIVE) {
                showLoading(sid);
            } else {
                hideLoading(sid);
            }
        });
    }
}
```

---

## 8. 参数默认值与工作目录解析

### 8.1 参数默认值

| 参数 | null 时的默认行为 |
|---|---|
| `agent` | 使用会话绑定的默认 agent |
| `modelId` | 使用会话绑定的默认模型 |
| `extraSystemPrompt` | 不追加额外系统提示 |
| `workspaceDir` | 见 8.2 |
| `userId` | 设置为 `null`（system） |
| `providerId` | 设置为 `null` |

### 8.2 工作目录解析优先级

`workspaceDir = null` 时按以下优先级解析：

1. **方法参数 `workspaceDir`** — 非 null 时直接使用
2. **InstanceContext ThreadLocal** — 当前线程绑定的目录
3. **Session.directory** — 从 `SessionService` 查询会话记录中的目录字段
4. **Instance.directory()** — 全局默认目录（`agentrt.rootDir` 或 `user.dir`）

---

## 9. 常见问题

### Q1: 回调是在哪个线程触发的？

回调在 `agentrt-callback` 独立线程上异步触发，**不阻塞 AgentRT 主流程**（MainLoopRunner、SessionStateTracker 等）。宿主如需更新 UI，必须在回调内自行 dispatch 到 UI 线程：

```java
// Swing
SwingUtilities.invokeLater(() -> updateUI(...));

// JavaFX
Platform.runLater(() -> updateUI(...));
```

### Q2: 同一 sessionID 能并发多个 promptAsync 吗？

不能。会话有互斥锁，第二个 promptAsync 会等待或报错。不同 sessionID 的 promptAsync 可以并发执行。

### Q3: onBusy 和 getSessionStatus 返回 ACTIVE 有什么区别？

两者含义一致，只是获取方式不同：
- `onBusy` — 实时回调，推理开始时立即推送
- `getSessionStatus` — 主动查询，读取数据库 `status=1`

### Q4: 批量查询性能如何？

`getSessionStatuses(List<String>)` 使用一条 `SELECT id, status FROM agentrt_session WHERE id IN (...)` SQL，无论传入多少 sessionID，只执行一次数据库查询。

### Q5: 没有注册 callback 时调用 promptAsync 会怎样？

如果未调用 `registerCallback` 且 `promptAsync` 也没传 callback，状态变化不会被通知——但 prompt 仍会正常执行。宿主可通过 `getSessionStatus` 事后查询状态。

---

## 10. 包结构

```
com.winning.ihs.agentrt.chat.api
├── AgentRTApi.java          // 嵌入式 API 接口
├── ChatStateCallback.java   // 状态回调接口（onBusy/onIdle/onError）
└── AgentRTApiImpl.java      // API 实现类（@Component）

com.winning.ihs.agentrt.sess.state
├── SessionStatus.java       // 会话状态枚举（IDLE/ACTIVE/ARCHIVED 等）
└── SessionStateTracker.java // 运行时状态跟踪器（内存+SSE+DB 同步）
```

---

## 11. 宿主业务状态对接示例

`ChatStateCallback` 的 3 个标准方法可以映射宿主应用的业务级状态字段。
以下以 MDT AUTO_STATUS 对接为例，展示完整模式。

### 11.1 回调 → 业务状态映射

| ChatStateCallback 方法 | MDT AUTO_STATUS | 常量 | 值 |
|---|---|---|---|
| `onBusy(sessionID)` | RUNNING | AUTO_STATUS_RUNNING | 1 |
| `onError(sessionID, error)` | FAILED | AUTO_STATUS_FAILED | 4 |
| `onIdle(sessionID)` | COMPLETED | AUTO_STATUS_COMPLETED | 3 |

### 11.2 时序保护 — onIdle 条件写入

按 ChatStateCallback 契约，异常场景回调顺序为 **onBusy → onError → onIdle**。
如果 `onIdle` 无条件写 COMPLETED，会把 `onError` 先写的 FAILED 覆盖。

**解决**：`onIdle` 仅在当前业务状态 == RUNNING(1) 时写入 COMPLETED(3)，否则跳过。

| 场景 | 回调序列 | 最终 AUTO_STATUS | 逻辑 |
|---|---|---|---|
| 正常完成 | onBusy → onIdle | COMPLETED(3) | onIdle: 当前=1 → 写 3 |
| 异常终止 | onBusy → onError → onIdle | FAILED(4) | onError 写 4，onIdle: 当前≠1 → 跳过 |
| 手动中止（abort） | onBusy → onIdle | COMPLETED(3) | onIdle: 当前=1 → 写 3（简化映射，中止=完成） |

### 11.3 完整实现示例

```java
@Component
public class AutoFlowStatusCallback implements ChatStateCallback {

    @Autowired MdtChatRecordRepository chatRecordRepo;
    @Autowired AutoFlowStatusPushService pushService;
    @Autowired AgentRTApi agentRTApi;

    /** 启动时注册为全局默认回调 */
    @PostConstruct
    public void init() {
        agentRTApi.registerCallback(this);
    }

    @Override
    public void onBusy(String sessionID) {
        updateAutoStatus(sessionID, AUTO_STATUS_RUNNING);
    }

    @Override
    public void onError(String sessionID, String error) {
        updateAutoStatus(sessionID, AUTO_STATUS_FAILED);
    }

    @Override
    public void onIdle(String sessionID) {
        // 时序保护：仅在当前状态为 RUNNING 时写入 COMPLETED
        MdtChatRecordPO record = chatRecordRepo
            .findFirstBySessionIdOrderByModifyAtDesc(sessionID).orElse(null);
        if (record == null) return;
        if (record.getAutoStatus() != null
                && record.getAutoStatus() == AUTO_STATUS_RUNNING) {
            record.setAutoStatus(AUTO_STATUS_COMPLETED);
            chatRecordRepo.save(record);
            pushService.pushStatusChange(record.getApplicationId(), AUTO_STATUS_COMPLETED);
        }
        // 当前状态 ≠ RUNNING（如已被 onError 设为 FAILED），跳过
    }

    private void updateAutoStatus(String sessionID, Integer autoStatus) {
        MdtChatRecordPO record = chatRecordRepo
            .findFirstBySessionIdOrderByModifyAtDesc(sessionID).orElse(null);
        if (record == null) return;
        record.setAutoStatus(autoStatus);
        chatRecordRepo.save(record);
        pushService.pushStatusChange(record.getApplicationId(), autoStatus);
    }
}
```

### 11.4 注册方式

通过 `registerCallback` 设置为全局默认，无需每次 `promptAsync` 传 per-call callback：

```java
// 1. 启动时注册（@PostConstruct 中）
agentRTApi.registerCallback(autoFlowStatusCallback);

// 2. 调用时使用简化版（4 参数），自动使用全局默认回调
agentRTApi.promptAsync("ses_001", "请分析数据", null, null);
```

### 11.5 关键要点

1. **只映射 3 个标准方法** — 不要扩展接口；扩展方法不会被 AgentRTApiImpl 永久监听器分发
2. **onIdle 必须条件写入** — 防止覆盖 onError 先写入的失败状态
3. **注册为全局默认** — 所有 promptAsync 调用自动使用，无需 per-call 传递
4. **回调在非业务线程触发** — `agentrt-callback` 独立线程，数据库操作需注意并发安全（Spring @Autowired repo 本身线程安全）
