package com.winning.ihs.agentrt.chat.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.tools.a2ui.A2uiTemplateInfoTool;
import com.winning.ihs.agentrt.tools.a2ui.AskQuestionTool;
import com.winning.ihs.agentrt.tools.a2ui.AwaitSurfaceTool;
import com.winning.ihs.agentrt.tools.a2ui.DisplaySurfaceTool;
import com.winning.ihs.agentrt.tools.agent.BatchTool;
import com.winning.ihs.agentrt.tools.agent.PlanEnterTool;
import com.winning.ihs.agentrt.tools.agent.PlanExitTool;
import com.winning.ihs.agentrt.tools.agent.SkillTool;
import com.winning.ihs.agentrt.tools.agent.TaskTool;
import com.winning.ihs.agentrt.tools.agent.TodoAddTool;
import com.winning.ihs.agentrt.tools.agent.TodoDelTool;
import com.winning.ihs.agentrt.tools.agent.TodoGetTool;
import com.winning.ihs.agentrt.tools.base.CallbackInvoke;
import com.winning.ihs.agentrt.tools.base.InvalidTool;
import com.winning.ihs.agentrt.tools.cli.CliToolBridgeTool;
import com.winning.ihs.agentrt.tools.cli.CliToolSearchTool;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.fs.ApplyPatchTool;
import com.winning.ihs.agentrt.tools.fs.EditTool;
import com.winning.ihs.agentrt.tools.fs.GlobTool;
import com.winning.ihs.agentrt.tools.fs.GrepTool;
import com.winning.ihs.agentrt.tools.fs.ListTool;
import com.winning.ihs.agentrt.tools.fs.MultiEditTool;
import com.winning.ihs.agentrt.tools.fs.ReadTool;
import com.winning.ihs.agentrt.tools.fs.WriteTool;
import com.winning.ihs.agentrt.tools.job.JobCancelTool;
import com.winning.ihs.agentrt.tools.job.JobListTool;
import com.winning.ihs.agentrt.tools.job.JobPauseTool;
import com.winning.ihs.agentrt.tools.job.JobResumeTool;
import com.winning.ihs.agentrt.tools.job.JobScheduleTool;
import com.winning.ihs.agentrt.tools.job.JobToolSupport;
import com.winning.ihs.agentrt.tools.lsp.LspTool;
import com.winning.ihs.agentrt.tools.mcp.McpCallBridgeTool;
import com.winning.ihs.agentrt.tools.mcp.McpSearchTool;
import com.winning.ihs.agentrt.tools.mcp.McpStatusTool;
import com.winning.ihs.agentrt.tools.mem.MemoryTool;
import com.winning.ihs.agentrt.tools.net.CodeSearchTool;
import com.winning.ihs.agentrt.tools.net.NetTool;
import com.winning.ihs.agentrt.tools.net.WebSearchTool;
import com.winning.ihs.agentrt.tools.rest.RestCallBridgeTool;
import com.winning.ihs.agentrt.tools.rest.RestHelpTool;
import com.winning.ihs.agentrt.tools.rest.RestListServicesTool;
import com.winning.ihs.agentrt.tools.rest.RestSearchTool;
import com.winning.ihs.agentrt.tools.rest.RestStatusTool;
import com.winning.ihs.agentrt.tools.shell.BashTool;

/**
    * 工具注册中心 — 管理内置 ToolCallback 的初始化和注册
    * 从 PromptService.java 提取：initToolCallbacks()、builtinToolCallbacks、getBuiltinToolCallbacks()
 */
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class); // 日志器

    private static volatile ToolRegistry INSTANCE; // 单例实例
    private List<ToolCallback> builtinToolCallbacks; // 内置工具回调列表

    public ToolRegistry() {
        INSTANCE = this;
    }

    /**
        * 初始化所有内置工具回调 — 由 PromptService.@PostConstruct 调用
     */
    public void initToolCallbacks() {
        // Initialize InteractService before tool registration
        new InteractService();
        InteractService.INSTANCE.init(AgentRTProp.INSTANCE);
        new CliToolSearchTool();
        new CliToolBridgeTool();
        new RestStatusTool();
        new RestListServicesTool();
        new RestSearchTool();
        new RestHelpTool();
        new RestCallBridgeTool();

        List<ToolCallback> callbacks = new ArrayList<>();
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new BashTool())[0], BashTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new ReadTool())[0], ReadTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new WriteTool())[0], WriteTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new EditTool())[0], EditTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new GlobTool())[0], GlobTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new GrepTool())[0], GrepTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new ListTool())[0], ListTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new MultiEditTool())[0], MultiEditTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new NetTool())[0], NetTool.prompt()));
        ToolCallback[] memCallbacks = ToolCallbacks.from(new MemoryTool());
        callbacks.add(new CallbackInvoke(memCallbacks[0], MemoryTool.promptGet()));
        callbacks.add(new CallbackInvoke(memCallbacks[1], MemoryTool.promptAppend()));
        callbacks.add(new CallbackInvoke(memCallbacks[2], MemoryTool.promptWrite()));
        callbacks.add(new CallbackInvoke(memCallbacks[3], MemoryTool.promptSearch()));
        callbacks.add(new CallbackInvoke(memCallbacks[4], MemoryTool.promptList()));
        callbacks.add(new CallbackInvoke(memCallbacks[5], MemoryTool.promptDelete()));
        callbacks.add(new CallbackInvoke(memCallbacks[6], MemoryTool.promptValidate()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new TodoGetTool())[0], TodoGetTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new TodoAddTool())[0], TodoAddTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new TodoDelTool())[0], TodoDelTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new WebSearchTool())[0], WebSearchTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new McpStatusTool())[0], McpStatusTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new McpSearchTool())[0], McpSearchTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new McpCallBridgeTool())[0], McpCallBridgeTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new CliToolSearchTool())[0], CliToolSearchTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new CliToolBridgeTool())[0], CliToolBridgeTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new RestStatusTool())[0], RestStatusTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new RestListServicesTool())[0], RestListServicesTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new RestSearchTool())[0], RestSearchTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new RestHelpTool())[0], RestHelpTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new RestCallBridgeTool())[0], RestCallBridgeTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new ApplyPatchTool())[0], ApplyPatchTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new BatchTool())[0], BatchTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new TaskTool())[0], TaskTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new PlanEnterTool())[0], PlanEnterTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new PlanExitTool())[0], PlanExitTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new CodeSearchTool())[0], CodeSearchTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new AskQuestionTool())[0], AskQuestionTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new AwaitSurfaceTool())[0], AwaitSurfaceTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new DisplaySurfaceTool())[0], DisplaySurfaceTool.prompt()));
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new A2uiTemplateInfoTool())[0], A2uiTemplateInfoTool.prompt()));
        if (DbQueryTool.hasConfig()) {
            callbacks.add(new CallbackInvoke(ToolCallbacks.from(new DbQueryTool())[0], DbQueryTool.prompt()));
        } else {
            log.info("Skip db_query registration: no valid db_connection.yaml datasource found");
        }
        callbacks.add(new CallbackInvoke(ToolCallbacks.from(new LspTool())[0], LspTool.prompt()));
        if (JobToolSupport.isEnabled()) {
            callbacks.add(new CallbackInvoke(ToolCallbacks.from(new JobScheduleTool())[0], JobScheduleTool.prompt()));
            callbacks.add(new CallbackInvoke(ToolCallbacks.from(new JobListTool())[0], JobListTool.prompt()));
            callbacks.add(new CallbackInvoke(ToolCallbacks.from(new JobPauseTool())[0], JobPauseTool.prompt()));
            callbacks.add(new CallbackInvoke(ToolCallbacks.from(new JobResumeTool())[0], JobResumeTool.prompt()));
            callbacks.add(new CallbackInvoke(ToolCallbacks.from(new JobCancelTool())[0], JobCancelTool.prompt()));
            log.info("Registered job_* tools (cluster job scheduling)");
        }
        callbacks.addAll(Arrays.asList(ToolCallbacks.from(new SkillTool())));
        callbacks.addAll(Arrays.asList(ToolCallbacks.from(new InvalidTool())));
        builtinToolCallbacks = callbacks;
        log.info("Initialized {} built-in tool callbacks", callbacks.size());
    }

    public static ToolRegistry getInstance() { return INSTANCE; }

    /** 获取内置工具回调列表 */
    public List<ToolCallback> getBuiltinToolCallbacks() {
        return builtinToolCallbacks;
    }
}