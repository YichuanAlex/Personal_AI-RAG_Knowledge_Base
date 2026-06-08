package com.winning.ihs.agentrt.testsupport;

import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.nio.file.Files;
import java.nio.file.Path;

/** 测试用 A2UI catalog fixture — 写入 blocking/display 模板并刷新 bundle 缓存 */
public final class A2uiTestFixtures {

    private A2uiTestFixtures() {}

    public static void installStandardCatalog(Path tempDir) throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);

        Path blocking = tempDir.resolve("dspace/system/a2ui/1.资格审核单.json");
        Files.createDirectories(blocking.getParent());
        Files.writeString(blocking, """
                {
                  "formId": "1.资格审核单",
                  "surfaceId": "illness_summary",
                  "catalogMeta": {
                    "mode": "blocking",
                    "description": "资格审核",
                    "keywords": ["审核", "资格"],
                    "stage": "申请"
                  },
                  "components": [],
                  "data": {}
                }
                """);

        Path display = tempDir.resolve("dspace/system/a2ui/8.门诊记录.json");
        Files.writeString(display, """
                {
                  "formId": "8.门诊记录",
                  "surfaceId": "outpatient_records",
                  "catalogMeta": {
                    "mode": "display",
                    "description": "门诊记录展示",
                    "keywords": ["门诊"],
                    "stage": "诊疗"
                  },
                  "components": [],
                  "data": {}
                }
                """);

        new BundleScopeService().getCurrentBundle();
    }
}
