package com.winning.ihs.agentrt.testsupport;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.PermissionEvaluationService;
import com.winning.ihs.agentrt.base.service.PermissionRequestManager;
import com.winning.ihs.agentrt.base.service.PermissionService;
import com.winning.ihs.agentrt.base.service.ProviderService;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.service.SystemService;
import com.winning.ihs.agentrt.base.service.WebPtyService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 每个测试方法前将 {@code agentrt-default.properties} 绑定到 {@link AgentRTProp#INSTANCE}，
 * 并安装轻量 Service 桩，替代已移除的 YamlBinder 静态 classpath 加载。
 * {@link SpringBootTest} 由 Spring {@link com.winning.ihs.agentrt.autoconfigure.AgentRTConfigurationBinder} 绑定，此处不覆盖。
 */
public class AgentRTPropTestExtension implements BeforeEachCallback {

    @Override
    public void beforeEach(ExtensionContext context) {
        if (!isSpringBootTest(context)) {
            AgentRTPropTestSupport.bindDefaultTestProperties();
            AgentRTProp.INSTANCE.getDgSpace().setRepoRoot("");
        }
        installServiceStubs();
    }

    private static boolean isSpringBootTest(ExtensionContext context) {
        return context.getRequiredTestClass().getAnnotation(SpringBootTest.class) != null;
    }

    private static void installServiceStubs() {
        if (ProviderService.INSTANCE == null) {
            new ProviderService();
        }
        if (SystemService.INSTANCE == null) {
            new SystemService();
        }
        if (WebPtyService.INSTANCE == null) {
            new WebPtyService();
        }
        if (PermissionService.INSTANCE == null) {
            PermissionEvaluationService evaluationService =
                    new PermissionEvaluationService(new com.winning.ihs.agentrt.base.service.AgentRulesetBuilder());
            new PermissionService(evaluationService, new PermissionRequestManager());
        }
        if (SessionService.INSTANCE == null) {
            new SessionService(null) {
                @Override
                public Session getById(String id) {
                    Session session = new Session();
                    session.setId(id);
                    session.setDirectory(System.getProperty("java.io.tmpdir"));
                    return session;
                }
            };
        }
    }
}
