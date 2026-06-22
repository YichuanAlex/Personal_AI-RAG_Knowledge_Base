package com.winning.ihs.agentrt.core.interact;

import java.util.List;
import java.util.Map;

/**
 * 交互输出格式化器 — formatOutput / formatQuestionOutput / formatSurfaceOutput / getTypeHint / stringify。
 * 从 ResumeWorker 提取。
 */
class InteractionOutputFormatter {

    static String formatOutput(InteractRequest req, String resultType) {
        switch (resultType) {
            case "timed_out":
                return "[Interaction timed out] The user did not respond within the time limit.";
            case "rejected":
                return "[Interaction rejected] The user dismissed the form without submitting.";
            case "replied": {
                Map<String, Object> data = req.getReplyData() != null ? req.getReplyData() : Map.of();
                if ("question".equals(req.getType())) {
                    return formatQuestionOutput(req, data);
                } else {
                    return formatSurfaceOutput(data);
                }
            }
        }
        return "Interaction result: " + resultType;
    }

    /**
     * 格式化问题回复输出 — 对应 TS ResumeWorker.formatOutput "question" 分支。
     */
    static String formatQuestionOutput(InteractRequest req, Map<String, Object> data) {
        Map<String, Object> payload = req.getPayload() != null ? req.getPayload() : Map.of();
        Object questionsObj = payload.get("questions");
        List<Map<String, Object>> questions = new java.util.ArrayList<>();
        if (questionsObj instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    questions.add((Map<String, Object>) m);
                }
            }
        }

        Object rawAnswers = data.get("answers");
        if (rawAnswers == null && data.get("data") instanceof Map<?, ?> nested) {
            rawAnswers = ((Map<?, ?>) nested).get("answers");
        }
        List<String> lines = new java.util.ArrayList<>();

        if (rawAnswers instanceof List<?> answersList) {
            for (int i = 0; i < answersList.size() && i < questions.size(); i++) {
                Object answer = answersList.get(i);
                String answerStr;
                if (answer instanceof List<?> innerList) {
                    answerStr = innerList.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "));
                } else {
                    answerStr = String.valueOf(answer);
                }
                String header = (String) questions.get(i).getOrDefault("header", "Q" + (i + 1));
                String qType = (String) questions.get(i).getOrDefault("type", "choice");
                String hint = getTypeHint(qType, questions.get(i));
                lines.add("\"" + header + "\"=\"" + answerStr + hint + "\"");
            }
        } else if (rawAnswers instanceof Map<?, ?>) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) rawAnswers).entrySet()) {
                String key = String.valueOf(entry.getKey());
                Object val = entry.getValue();
                String valStr;
                if (val instanceof List<?> innerList) {
                    valStr = innerList.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "));
                } else {
                    valStr = String.valueOf(val);
                }
                lines.add("\"" + key + "\"=\"" + valStr + "\"");
            }
        }

        if (lines.isEmpty()) {
            return "User has responded: " + data + ". You can now continue with the user's answers in mind.";
        }
        return "User has responded: " + String.join(", ", lines) + ". You can now continue with the user's answers in mind.";
    }

    /** 获取问题输出格式的类型提示后缀 */
    static String getTypeHint(String qType, Map<String, Object> question) {
        switch (qType) {
            case "date": return "(日期)";
            case "datetime": return "(日期时间)";
            case "time": return "(时间)";
            case "number":
                Object unit = question.get("unit");
                return unit != null && !String.valueOf(unit).isEmpty() ? "(" + unit + ")" : "(数值)";
            case "textarea": return "(文本)";
            default: return "";
        }
    }

    /**
     * 格式化表面回复输出 — 对应 TS ResumeWorker.formatOutput "surface" 分支。
     */
    static String formatSurfaceOutput(Map<String, Object> data) {
        List<String> parts = new java.util.ArrayList<>();

        // __actionDesc
        Object actionDescObj = data.get("__actionDesc");
        String actionDesc;
        if (actionDescObj instanceof List<?> list && !list.isEmpty()) {
            actionDesc = String.valueOf(list.get(0));
        } else {
            actionDesc = "submitted";
        }
        parts.add("__actionDesc=\"" + actionDesc + "\"");

        // __success
        Object successObj = data.get("__success");
        boolean success;
        if (successObj instanceof List<?> list && !list.isEmpty()) {
            success = "true".equals(String.valueOf(list.get(0)));
        } else {
            success = false;
        }
        parts.add("__success=\"" + (success ? "true" : "false") + "\"");

        // Optional: __data
        Object dataObj = data.get("__data");
        if (dataObj != null) {
            parts.add("__data=\"" + stringify(dataObj) + "\"");
        }

        // Optional: __message
        Object messageObj = data.get("__message");
        if (messageObj != null) {
            parts.add("__message=\"" + String.valueOf(messageObj) + "\"");
        }

        // Optional: __code
        Object codeObj = data.get("__code");
        if (codeObj != null) {
            parts.add("__code=\"" + String.valueOf(codeObj) + "\"");
        }

        // Optional: __a2uiActionAgentRely — 后端 API 返回的 agentRely 指令，
        // 需要序列化到 AI 模型可见的工具结果中，驱动 agent 自动路由到后续流程。
        Object agentRelyObj = data.get("__a2uiActionAgentRely");
        if (agentRelyObj != null) {
            String agentRely;
            if (agentRelyObj instanceof List<?> list && !list.isEmpty()) {
                agentRely = String.valueOf(list.get(0));
            } else {
                agentRely = String.valueOf(agentRelyObj);
            }
            if (!agentRely.isEmpty()) {
                parts.add("__a2uiActionAgentRely=\"" + agentRely + "\"");
            }
        }

        return "User has responded: " + String.join(", ", parts) + ". You can now continue with the user's answers in mind.";
    }

    /** 简单 JSON 序列化 — 用于 Map/Object 值 */
    static String stringify(Object obj) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(obj);
        } catch (Exception e) {
            return String.valueOf(obj);
        }
    }
}