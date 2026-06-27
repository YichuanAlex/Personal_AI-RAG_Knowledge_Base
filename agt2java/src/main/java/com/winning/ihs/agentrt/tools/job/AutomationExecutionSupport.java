package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.job.execute.HeadlessPromptRunner;

import java.util.LinkedHashMap;
import java.util.Map;

/** dialog 自动化无人值守执行 — 上下文声明、metadata、交互拒绝文案。 */
public final class AutomationExecutionSupport {

    public static final String ERROR_CODE = "AUTOMATION_NO_INTERACT";
    public static final String DISPLAY_AUTOMATION_TASK = "automation_task";

    public static final String EXTRA_SYSTEM_PROMPT =
            "当前为无人值守的自动化任务执行（automation）。"
                    + "禁止调用需要用户填表、点按钮或等待人工回复的工具（如 ask_question、await_surface、todo_orchestrate）。"
                    + "若缺少信息，请基于已有上下文自行合理假设并继续完成目标；"
                    + "若无法完成，请用文本说明原因，不要挂起等待用户。";

    private AutomationExecutionSupport() {}

    public static Map<String, Object> noInteractError() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("error", ERROR_CODE);
        map.put("message", "无人值守自动化任务不能等待用户交互，请改用其他方式完成或给出文字结论");
        return map;
    }

    public static Map<String, Object> buildSyntheticMetadata(JobDef def, JobTodo todo) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("display", DISPLAY_AUTOMATION_TASK);
        meta.put("executionMode", "automation");
        meta.put("allowSuspend", false);
        if (def != null) {
            if (def.getJobKey() != null) {
                meta.put("jobKey", def.getJobKey());
            }
            String displayName = def.getDisplayName() != null ? def.getDisplayName() : def.getName();
            if (displayName != null) {
                meta.put("displayName", displayName);
            }
        }
        if (todo != null) {
            if (todo.getId() != null) {
                meta.put("todoId", todo.getId());
            }
            if (todo.getTriggerMode() != null) {
                meta.put("triggerMode", todo.getTriggerMode());
            }
            if (todo.getFireAt() > 0) {
                meta.put("fireAt", todo.getFireAt());
            }
        }
        return meta;
    }

    public static String jobSessionId(JobTodo todo) {
        return todo != null ? HeadlessPromptRunner.jobSessionId(todo.getId()) : null;
    }

    public static boolean isJobAutomationSessionId(String sessionId) {
        return sessionId != null && sessionId.startsWith("ses_job_");
    }
}
