package com.winning.ihs.agentrt.core.agt2ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiReasoningServiceTest {

    @Test
    void validateRequestAcceptsFullPayload() {
        A2uiReasoningService.ReasoningRequest request = new A2uiReasoningService.ReasoningRequest(
                "1.病情摘要",
                List.of(
                        new A2uiReasoningService.InputParam("sessionStorage", "encounterId", "string", "就诊ID"),
                        new A2uiReasoningService.InputParam("reasoning", "doctorCode", "string", "医生编号")
                ),
                "sess-001",
                "当前会诊患者张建国"
        );
        assertThat(A2uiReasoningService.validateRequest(request)).isEmpty();
    }

    @Test
    void validateRequestRejectsMissingFormId() {
        A2uiReasoningService.ReasoningRequest request = new A2uiReasoningService.ReasoningRequest(
                "",
                List.of(),
                null,
                null
        );
        assertThat(A2uiReasoningService.validateRequest(request)).isNotEmpty();
    }

    @Test
    void parseReasoningResultHandlesMarkdownJson() {
        List<A2uiReasoningService.InputParam> params = List.of(
                new A2uiReasoningService.InputParam("reasoning", "doctorCode", "string", "医生编号"),
                new A2uiReasoningService.InputParam("reasoning", "age", "number", "年龄"),
                new A2uiReasoningService.InputParam("reasoning", "isUrgent", "boolean", "是否紧急")
        );
        A2uiReasoningService.ReasoningResult result = A2uiReasoningService.parseReasoningResult(
                """
                        ```json
                        {"doctorCode":"D001","age":65,"isUrgent":true}
                        ```
                        """,
                params
        );
        assertThat(result.values()).containsEntry("doctorCode", "D001");
        assertThat(result.values()).containsEntry("age", 65.0);
        assertThat(result.values()).containsEntry("isUrgent", true);
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void normalizeValueCoercesTypes() {
        assertThat(A2uiReasoningService.normalizeValue("hello", "string")).isEqualTo("hello");
        assertThat(A2uiReasoningService.normalizeValue("3.14", "number")).isEqualTo(3.14);
        assertThat(A2uiReasoningService.normalizeValue("true", "boolean")).isEqualTo(true);
        assertThat(A2uiReasoningService.normalizeValue("maybe", "boolean")).isNull();
    }

    @Test
    void reasonReturnsEmptyWhenNoReasoningParams() {
        A2uiReasoningService.ReasoningResult result = A2uiReasoningService.reason(
                new A2uiReasoningService.ReasoningRequest(
                        "test",
                        List.of(new A2uiReasoningService.InputParam("sessionStorage", "encounterId", "string", "就诊ID")),
                        null,
                        null
                )
        );
        assertThat(result.values()).isEmpty();
        assertThat(result.errors()).isEmpty();
    }
}
