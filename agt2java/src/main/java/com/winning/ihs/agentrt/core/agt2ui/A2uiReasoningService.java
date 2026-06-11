package com.winning.ihs.agentrt.core.agt2ui;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A2UI 模板参数推理服务 — mirrors TS A2uiReasoningService.ts。
 */
public final class A2uiReasoningService {

    private static final Logger log = LoggerFactory.getLogger(A2uiReasoningService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern CODE_BLOCK = Pattern.compile("^```(?:json)?\\s*\\n([\\s\\S]*?)\\n```$");

    private A2uiReasoningService() {}

    public record InputParam(String source, String name, String dataType, String desc) {}

    public record ReasoningRequest(String formId, List<InputParam> inputParams, String sessionID, String sessionContext) {}

    public record ReasoningError(String name, String message) {}

    public record ReasoningResult(Map<String, Object> values, List<ReasoningError> errors) {}

    public static List<String> validateRequest(ReasoningRequest request) {
        List<String> issues = new ArrayList<>();
        if (request == null) {
            issues.add("request body is required");
            return issues;
        }
        if (request.formId() == null || request.formId().isBlank()) {
            issues.add("formId is required");
        }
        if (request.inputParams() == null) {
            issues.add("inputParams is required");
            return issues;
        }
        for (int i = 0; i < request.inputParams().size(); i++) {
            InputParam param = request.inputParams().get(i);
            if (param == null) {
                issues.add("inputParams[" + i + "] is required");
                continue;
            }
            if (!"sessionStorage".equals(param.source()) && !"reasoning".equals(param.source())) {
                issues.add("inputParams[" + i + "].source must be sessionStorage or reasoning");
            }
            if (param.name() == null || param.name().isBlank()) {
                issues.add("inputParams[" + i + "].name is required");
            }
            if (!"string".equals(param.dataType()) && !"number".equals(param.dataType()) && !"boolean".equals(param.dataType())) {
                issues.add("inputParams[" + i + "].dataType must be string, number, or boolean");
            }
            if (param.desc() == null || param.desc().isBlank()) {
                issues.add("inputParams[" + i + "].desc is required");
            }
        }
        return issues;
    }

    public static ReasoningResult reason(ReasoningRequest request) {
        List<InputParam> reasoningParams = request.inputParams().stream()
                .filter(p -> "reasoning".equals(p.source()))
                .toList();
        Map<String, Object> values = new LinkedHashMap<>();
        List<ReasoningError> errors = new ArrayList<>();
        if (reasoningParams.isEmpty()) {
            return new ReasoningResult(values, errors);
        }

        String paramList = reasoningParams.stream()
                .map(p -> "- name: " + p.name() + ", dataType: " + p.dataType() + ", desc: " + p.desc())
                .reduce((a, b) -> a + "\n" + b)
                .orElse("");

        String systemPrompt = String.join("\n",
                "你是一个参数推理引擎。根据给定的参数描述和会话上下文，推断每个参数的值。",
                "请以 JSON 格式返回，格式为：{ \"<name>\": <value> }",
                "value 的类型须与 dataType 一致：string 为字符串，number 为数字，boolean 为 true/false。",
                "如果无法推断某个参数的值，将其设为 null。",
                "只返回 JSON，不要包含任何其他文字。"
        );
        String userPrompt = request.sessionContext() != null && !request.sessionContext().isBlank()
                ? "需要推理的参数：\n" + paramList + "\n\n会话上下文：\n" + request.sessionContext()
                : "需要推理的参数：\n" + paramList;

        log.info("a2ui reasoning request: formId={}, sessionID={}, reasoningCount={}",
                request.formId(), request.sessionID() != null ? request.sessionID() : "",
                reasoningParams.size());

        try {
            ChatResponse response = ChatModelFactory.INSTANCE.getDefaultChatModel().call(new Prompt(List.of(
                    new SystemMessage(systemPrompt),
                    new UserMessage(userPrompt)
            )));
            String text = response.getResult() != null && response.getResult().getOutput() != null
                    ? response.getResult().getOutput().getText() : "";
            ReasoningResult parsed = parseReasoningResult(text, reasoningParams);
            values.putAll(parsed.values());
            errors.addAll(parsed.errors());
            log.info("a2ui reasoning completed: sessionID={}, valueCount={}, errorCount={}",
                    request.sessionID() != null ? request.sessionID() : "",
                    values.size(), errors.size());
        } catch (Exception e) {
            log.error("a2ui reasoning failed: sessionID={}, error={}",
                    request.sessionID() != null ? request.sessionID() : "", e.getMessage());
            for (InputParam param : reasoningParams) {
                errors.add(new ReasoningError(param.name(), "reasoning failed: " + e.getMessage()));
            }
        }
        return new ReasoningResult(values, errors);
    }

    public static ReasoningResult parseReasoningResult(String text, List<InputParam> params) {
        Map<String, Object> values = new LinkedHashMap<>();
        List<ReasoningError> errors = new ArrayList<>();
        if (text == null) text = "";

        String jsonText = text.trim();
        Matcher matcher = CODE_BLOCK.matcher(jsonText);
        if (matcher.matches()) {
            jsonText = matcher.group(1).trim();
        }

        Map<String, Object> parsed;
        try {
            parsed = MAPPER.readValue(jsonText, MAPPER.getTypeFactory().constructMapType(LinkedHashMap.class, String.class, Object.class));
        } catch (Exception e) {
            for (InputParam param : params) {
                errors.add(new ReasoningError(param.name(),
                        "LLM output parse failed: " + jsonText.substring(0, Math.min(jsonText.length(), 100))));
            }
            return new ReasoningResult(values, errors);
        }

        for (InputParam param : params) {
            Object raw = parsed.get(param.name());
            if (raw == null) {
                errors.add(new ReasoningError(param.name(), "LLM returned null/undefined"));
                continue;
            }
            Object normalized = normalizeValue(raw, param.dataType());
            if (normalized != null) {
                values.put(param.name(), normalized);
            } else {
                errors.add(new ReasoningError(param.name(),
                        "type mismatch: expected " + param.dataType() + ", got "
                                + raw.getClass().getSimpleName() + " ("
                                + String.valueOf(raw).substring(0, Math.min(String.valueOf(raw).length(), 50)) + ")"));
            }
        }
        return new ReasoningResult(values, errors);
    }

    public static Object normalizeValue(Object raw, String dataType) {
        if (raw == null || dataType == null) return null;
        return switch (dataType) {
            case "string" -> raw instanceof String s ? s : String.valueOf(raw);
            case "number" -> normalizeNumber(raw);
            case "boolean" -> normalizeBoolean(raw);
            default -> raw;
        };
    }

    private static Object normalizeNumber(Object raw) {
        if (raw instanceof Number number) {
            double value = number.doubleValue();
            return Double.isNaN(value) ? null : value;
        }
        try {
            double value = Double.parseDouble(String.valueOf(raw));
            return Double.isNaN(value) ? null : value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Object normalizeBoolean(Object raw) {
        if (raw instanceof Boolean bool) return bool;
        if ("true".equals(String.valueOf(raw)) || Integer.valueOf(1).equals(raw)) return true;
        if ("false".equals(String.valueOf(raw)) || Integer.valueOf(0).equals(raw)) return false;
        return null;
    }
}
