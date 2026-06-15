package com.winning.ihs.agentrt.chat.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.tools.base.CallbackInvoke;
import com.winning.ihs.agentrt.tools.base.InvalidTool;
import com.winning.ihs.agentrt.tools.file.ApplyPatchTool;
import com.winning.ihs.agentrt.tools.file.EditTool;
import com.winning.ihs.agentrt.tools.file.GlobTool;
import com.winning.ihs.agentrt.tools.file.GrepTool;
import com.winning.ihs.agentrt.tools.file.ListTool;
import com.winning.ihs.agentrt.tools.file.MultiEditTool;
import com.winning.ihs.agentrt.tools.file.ReadTool;
import com.winning.ihs.agentrt.tools.file.WriteTool;
import com.winning.ihs.agentrt.tools.shell.BashTool;
import com.winning.ihs.agentrt.tools.agent.BatchTool;
import com.winning.ihs.agentrt.tools.agent.PlanEnterTool;
import com.winning.ihs.agentrt.tools.agent.PlanExitTool;
import com.winning.ihs.agentrt.tools.agent.SkillTool;
import com.winning.ihs.agentrt.tools.agent.TaskTool;
import com.winning.ihs.agentrt.tools.a2ui.A2uiTemplateInfoTool;
import com.winning.ihs.agentrt.tools.a2ui.AskQuestionTool;
import com.winning.ihs.agentrt.tools.a2ui.AwaitSurfaceTool;
import com.winning.ihs.agentrt.tools.a2ui.DisplaySurfaceTool;
import com.winning.ihs.agentrt.tools.net.CodeSearchTool;
import com.winning.ihs.agentrt.tools.net.NetTool;
import com.winning.ihs.agentrt.tools.net.WebSearchTool;
import com.winning.ihs.agentrt.tools.job.JobCancelTool;
import com.winning.ihs.agentrt.tools.job.JobListTool;
import com.winning.ihs.agentrt.tools.job.JobPauseTool;
import com.winning.ihs.agentrt.tools.job.JobResumeTool;
import com.winning.ihs.agentrt.tools.job.JobScheduleTool;
import com.winning.ihs.agentrt.tools.job.JobToolSupport;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import com.winning.ihs.agentrt.tools.agent.TodoGetTool;
import com.winning.ihs.agentrt.tools.agent.TodoAddTool;
import com.winning.ihs.agentrt.tools.agent.TodoDelTool;
import com.winning.ihs.agentrt.tools.agent.TodoOrchestrateTool;
import com.winning.ihs.agentrt.tools.db.DbHelpTool;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.db.DbSchemaTool;
import com.winning.ihs.agentrt.tools.db.DbStatusTool;
import com.winning.ihs.agentrt.tools.lsp.LspTool;
import com.winning.ihs.agentrt.tools.mcp.McpCallBridgeTool;
import com.winning.ihs.agentrt.tools.mcp.McpHelpTool;
import com.winning.ihs.agentrt.tools.mcp.McpStatusTool;
import com.winning.ihs.agentrt.tools.mcp.McpSearchTool;
import com.winning.ihs.agentrt.tools.cli.CliToolBridgeTool;
import com.winning.ihs.agentrt.tools.cli.CliToolSearchTool;
import com.winning.ihs.agentrt.tools.rest.RestCallBridgeTool;
import com.winning.ihs.agentrt.tools.rest.RestHelpTool;
import com.winning.ihs.agentrt.tools.rest.RestListServicesTool;
import com.winning.ihs.agentrt.tools.rest.RestSearchTool;
import com.winning.ihs.agentrt.tools.rest.RestStatusTool;
import com.winning.ihs.agentrt.tools.srch.ToolSearchTool;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.support.ToolCallbacks;

import java.util.*;

/**
 * 工具注册中心 — 管理内置 ToolCallback 的初始化和注册。
 *
 * 从 PromptService.java 提取：initToolCallbacks()、builtinToolCallbacks、getBuiltinToolCallbacks()。
 */
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private static volatile ToolRegistry INSTANCE;
    private List<ToolCallback> builtinToolCallbacks;

    public ToolRegistry() {
        INSTANCE = this;
    }

    /**
     * 初始化所有内置工具回调 — 由 PromptService.@PostConstruct 调用。
     */
    public void initToolCallbacks() {
        new InteractService();
        InteractService.INSTANCE.init(AgentRTProp.INSTANCE);
        new CliToolSearchTool();
        new CliToolBridgeTool();
        new ToolSearchTool();
        new McpHelpTool();

        List<ToolCallback> callbacks = new ArrayList<>();

        registerFsTools(callbacks);
        registerNetTools(callbacks);
        registerMemoryTools(callbacks);
        registerTodoTools(callbacks);
        registerMcpCliTools(callbacks);
        registerDiscoveryTools(callbacks);
        registerRestTools(callbacks);
        registerAgentTools(callbacks);
        registerUiTools(callbacks);
        registerDbAndJobTools(callbacks);
        registerBaseTools(callbacks);

        builtinToolCallbacks = callbacks;
        log.info("Initialized {} built-in tool callbacks", callbacks.size());
    }

    // ---- 文件系统工具 ----

    private static void registerFsTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new BashTool(), BashTool.prompt());
        registerOne(callbacks, new ReadTool(), ReadTool.prompt());
        registerOne(callbacks, new WriteTool(), WriteTool.prompt());
        registerOne(callbacks, new EditTool(), EditTool.prompt());
        registerOne(callbacks, new GlobTool(), GlobTool.prompt());
        registerOne(callbacks, new GrepTool(), GrepTool.prompt());
        registerOne(callbacks, new ListTool(), ListTool.prompt());
        registerOne(callbacks, new MultiEditTool(), MultiEditTool.prompt());
        registerOne(callbacks, new ApplyPatchTool(), ApplyPatchTool.prompt());
    }

    // ---- 网络工具 ----

    private static void registerNetTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new NetTool(), NetTool.prompt());
        registerOne(callbacks, new WebSearchTool(), WebSearchTool.prompt());
        registerOne(callbacks, new CodeSearchTool(), CodeSearchTool.prompt());
    }

    // ---- 记忆工具 ----

    private static void registerMemoryTools(List<ToolCallback> callbacks) {
        if (!MemoryToolSupport.isEnabled()) {
            log.info("Skip memory_* registration: memory.enabled=false");
            return;
        }
        ToolCallback[] tcs = ToolCallbacks.from(new com.winning.ihs.agentrt.core.memory.tool.MemoryTools());
        callbacks.add(new CallbackInvoke(tcs[0], com.winning.ihs.agentrt.core.memory.tool.MemoryTools.promptWrite()));
        callbacks.add(new CallbackInvoke(tcs[1], com.winning.ihs.agentrt.core.memory.tool.MemoryTools.promptSearch()));
        callbacks.add(new CallbackInvoke(tcs[2], com.winning.ihs.agentrt.core.memory.tool.MemoryTools.promptSessionSearch()));
    }

    // ---- 待办工具 ----

    private static void registerTodoTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new TodoGetTool(), TodoGetTool.prompt());
        registerOne(callbacks, new TodoAddTool(), TodoAddTool.prompt());
        registerOne(callbacks, new TodoDelTool(), TodoDelTool.prompt());
        registerOne(callbacks, new TodoOrchestrateTool(), TodoOrchestrateTool.prompt());
    }

    // ---- MCP / CLI 桥接工具 ----

    private static void registerMcpCliTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new McpStatusTool(), McpStatusTool.prompt());
        registerOne(callbacks, new McpSearchTool(), McpSearchTool.prompt());
        registerOne(callbacks, new McpHelpTool(), McpHelpTool.prompt());
        registerOne(callbacks, new McpCallBridgeTool(), McpCallBridgeTool.prompt());
        registerOne(callbacks, new CliToolSearchTool(), CliToolSearchTool.prompt());
        registerOne(callbacks, new CliToolBridgeTool(), CliToolBridgeTool.prompt());
    }

    private static void registerDiscoveryTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new ToolSearchTool(), ToolSearchTool.prompt());
    }

    // ---- REST 桥接工具 ----

    private static void registerRestTools(List<ToolCallback> callbacks) {
        if (!AgentRTProp.INSTANCE.getRest().isEnabled()) {
            log.info("Skip rest_* registration: rest.enabled=false");
            return;
        }
        registerOne(callbacks, new RestHelpTool(), RestHelpTool.prompt());
        registerOne(callbacks, new RestListServicesTool(), RestListServicesTool.prompt());
        registerOne(callbacks, new RestSearchTool(), RestSearchTool.prompt());
        registerOne(callbacks, new RestStatusTool(), RestStatusTool.prompt());
        registerOne(callbacks, new RestCallBridgeTool(), RestCallBridgeTool.prompt());
        log.info("Registered rest_* bridge tools (rest.enabled=true)");
    }

    // ---- Agent 编排工具 ----

    private static void registerAgentTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new BatchTool(), BatchTool.prompt());
        registerOne(callbacks, new TaskTool(), TaskTool.prompt());
        registerOne(callbacks, new PlanEnterTool(), PlanEnterTool.prompt());
        registerOne(callbacks, new PlanExitTool(), PlanExitTool.prompt());
    }

    // ---- UI 交互工具 ----

    private static void registerUiTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new AskQuestionTool(), AskQuestionTool.prompt());
        registerOne(callbacks, new AwaitSurfaceTool(), AwaitSurfaceTool.prompt());
        registerOne(callbacks, new DisplaySurfaceTool(), DisplaySurfaceTool.prompt());
        registerOne(callbacks, new A2uiTemplateInfoTool(), A2uiTemplateInfoTool.prompt());
    }

    // ---- 数据库 / 定时任务工具 ----

    private static void registerDbAndJobTools(List<ToolCallback> callbacks) {
        if (DbQueryTool.hasConfig()) {
            registerOne(callbacks, new DbStatusTool(), DbStatusTool.prompt());
            registerOne(callbacks, new DbQueryTool(), DbQueryTool.prompt());
            if (DbSchemaTool.hasSchemaCatalog()) {
                registerOne(callbacks, new DbSchemaTool(), DbSchemaTool.prompt());
                registerOne(callbacks, new DbHelpTool(), DbHelpTool.prompt());
                log.info("Registered db_schema + db_help (schema catalog present)");
            } else {
                log.info("Skip db_schema/db_help: no schema MD under dbs/{{datasource}}/");
            }
        } else {
            log.info("Skip db_* registration: no valid db_connection.yaml datasource found");
        }
        if (JobToolSupport.isEnabled()) {
            registerOne(callbacks, new JobScheduleTool(), JobScheduleTool.prompt());
            registerOne(callbacks, new JobListTool(), JobListTool.prompt());
            registerOne(callbacks, new JobPauseTool(), JobPauseTool.prompt());
            registerOne(callbacks, new JobResumeTool(), JobResumeTool.prompt());
            registerOne(callbacks, new JobCancelTool(), JobCancelTool.prompt());
            log.info("Registered job_* tools (cluster job scheduling)");
        }
    }

    // ---- 基础工具（Skill、Invalid、Lsp） ----

    private static void registerBaseTools(List<ToolCallback> callbacks) {
        registerOne(callbacks, new LspTool(), LspTool.prompt());
        callbacks.addAll(Arrays.asList(ToolCallbacks.from(new SkillTool())));
        callbacks.addAll(Arrays.asList(ToolCallbacks.from(new InvalidTool())));
    }

    // ---- 辅助方法 ----

    /** 注册单个工具（单 callback + 单 prompt 模式）。 */
    private static void registerOne(List<ToolCallback> callbacks, Object tool, String desc) {
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(tool)[0], desc));
    }

    // ---- 对外接口 ----

    public static ToolRegistry getInstance() { return INSTANCE; }

    public List<ToolCallback> getBuiltinToolCallbacks() {
        return builtinToolCallbacks;
    }
}