package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.service.AgentRulesetBuilder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionServiceTest {

    private PermissionService createService() {
        PermissionEvaluationService evaluationService = new PermissionEvaluationService(new AgentRulesetBuilder());
        PermissionRequestManager requestManager = new PermissionRequestManager();
        return new PermissionService(evaluationService, requestManager);
    }

    @Test
    void shouldAllowAliasToolsMappedToEditPermission() {
        PermissionService service = createService();

        assertThat(service.evaluate("multiedit", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
        assertThat(service.evaluate("apply_patch", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
    }

    @Test
    void shouldAllowSessionToolsMappedToReadPermission() {
        PermissionService service = createService();

        assertThat(service.evaluate("todo_get", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
        assertThat(service.evaluate("todo_add", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
        assertThat(service.evaluate("batch", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
    }
}