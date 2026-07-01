package com.winning.ihs.agentrt.chat.tools;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;

import com.winning.ihs.agentrt.tools.a2ui.A2uiTemplateInfoTool;
import com.winning.ihs.agentrt.tools.a2ui.AskQuestionTool;
import com.winning.ihs.agentrt.tools.a2ui.AwaitSurfaceTool;
import com.winning.ihs.agentrt.tools.a2ui.DisplaySurfaceTool;
import com.winning.ihs.agentrt.tools.base.AgentTool;
import com.winning.ihs.agentrt.tools.base.AgentToolRegistry;
import com.winning.ihs.agentrt.tools.base.InvalidTool;
import com.winning.ihs.agentrt.tools.base.TaskTool;
import com.winning.ihs.agentrt.tools.batch.BatchTool;
import com.winning.ihs.agentrt.tools.cli.CliToolBridgeTool;
import com.winning.ihs.agentrt.tools.db.DbHelpTool;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import com.winning.ihs.agentrt.tools.db.DbSchemaTool;
import com.winning.ihs.agentrt.tools.db.DbStatusTool;
import com.winning.ihs.agentrt.tools.file.ApplyPatchTool;
import com.winning.ihs.agentrt.tools.file.EditTool;
import com.winning.ihs.agentrt.tools.file.GlobTool;
import com.winning.ihs.agentrt.tools.file.GrepTool;
import com.winning.ihs.agentrt.tools.file.ListTool;
import com.winning.ihs.agentrt.tools.file.MultiEditTool;
import com.winning.ihs.agentrt.tools.file.ReadTool;
import com.winning.ihs.agentrt.tools.file.WriteBeginTool;
import com.winning.ihs.agentrt.tools.file.WriteContentTool;
import com.winning.ihs.agentrt.tools.group.SeatQueueTool;
import com.winning.ihs.agentrt.tools.job.JobCancelTool;
import com.winning.ihs.agentrt.tools.job.JobListTool;
import com.winning.ihs.agentrt.tools.job.JobPauseTool;
import com.winning.ihs.agentrt.tools.job.JobResumeTool;
import com.winning.ihs.agentrt.tools.job.JobScheduleTool;
import com.winning.ihs.agentrt.tools.lsp.LspTool;
import com.winning.ihs.agentrt.tools.mcp.McpCallBridgeTool;
import com.winning.ihs.agentrt.tools.mcp.McpHelpTool;
import com.winning.ihs.agentrt.tools.mcp.McpListToolsTool;
import com.winning.ihs.agentrt.tools.mcp.McpStatusTool;
import com.winning.ihs.agentrt.tools.knowledge.KnowledgeSearchTool;
import com.winning.ihs.agentrt.tools.knowledge.KnowledgeToolSupport;
import com.winning.ihs.agentrt.tools.mem.MemorySearchTool;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import com.winning.ihs.agentrt.tools.mem.MemoryWriteTool;
import com.winning.ihs.agentrt.tools.mem.SessionSearchTool;
import com.winning.ihs.agentrt.tools.net.CodeSearchTool;
import com.winning.ihs.agentrt.tools.net.NetTool;
import com.winning.ihs.agentrt.tools.web.WebSearchTool;
import com.winning.ihs.agentrt.tools.rest.RestCallBridgeTool;
import com.winning.ihs.agentrt.tools.rest.RestHelpTool;
import com.winning.ihs.agentrt.tools.rest.RestListToolsTool;
import com.winning.ihs.agentrt.tools.rest.RestStatusTool;
import com.winning.ihs.agentrt.tools.shell.BashTool;
import com.winning.ihs.agentrt.tools.skill.SkillTool;
import com.winning.ihs.agentrt.tools.srch.ToolSearchTool;
import com.winning.ihs.agentrt.tools.todo.TodoAddTool;
import com.winning.ihs.agentrt.tools.todo.TodoDelTool;
import com.winning.ihs.agentrt.tools.todo.TodoGetTool;
import com.winning.ihs.agentrt.tools.todo.TodoOrchestrateTool;

/**
 * 工具注册中心 — 管理内置 AgentTool 的初始化，并导出 Spring AI ToolCallback。
 */
public class ToolRegistry {

    private static final Logger log = LoggerFactory.getLogger(ToolRegistry.class);

    private static volatile ToolRegistry INSTANCE;
    private List<AgentTool> builtinAgentTools;
    private List<ToolCallback> builtinToolCallbacks;

    public ToolRegistry() {
        INSTANCE = this;
    }

    /** 初始化所有内置工具 — 由 ChatService.@PostConstruct 调用。 */
    public void initToolCallbacks() {
        List<AgentTool> tools = new ArrayList<>();
        registerFsTools(tools);
        registerNetTools(tools);
        registerMemoryTools(tools);
        registerKnowledgeTools(tools);
        registerTodoTools(tools);
        registerMcpCliTools(tools);
        registerDiscoveryTools(tools);
        registerRestTools(tools);
        registerAgentTools(tools);
        registerUiTools(tools);
        registerDbAndJobTools(tools);
        registerBaseTools(tools);

        builtinAgentTools = List.copyOf(tools);
        AgentToolRegistry.setBuiltinTools(builtinAgentTools);
        builtinToolCallbacks = AgentToolRegistry.toCallbacks();
        log.info("Initialized {} built-in agent tools ({} callbacks)",
                builtinAgentTools.size(), builtinToolCallbacks.size());
    }

    private static void registerFsTools(List<AgentTool> tools) {
        tools.add(new BashTool());
        tools.add(new ReadTool());
        tools.add(new WriteBeginTool());
        tools.add(new WriteContentTool());
        // WriteTool 保留实现供单测/历史兼容，不再注册到内置工具中心（统一 write_begin + write_content）
        tools.add(new EditTool());
        tools.add(new GlobTool());
        tools.add(new GrepTool());
        tools.add(new ListTool());
        tools.add(new MultiEditTool());
        tools.add(new ApplyPatchTool());
    }

    private static void registerNetTools(List<AgentTool> tools) {
        tools.add(new NetTool());
        tools.add(new WebSearchTool());
        tools.add(new CodeSearchTool());
    }

    private static void registerMemoryTools(List<AgentTool> tools) {
        if (!MemoryToolSupport.isEnabled()) {
            log.info("Skip memory_* registration: memory.enabled=false");
            return;
        }
        tools.add(new MemoryWriteTool());
        tools.add(new MemorySearchTool());
        tools.add(new SessionSearchTool());
    }

    private static void registerTodoTools(List<AgentTool> tools) {
        tools.add(new TodoGetTool());
        tools.add(new TodoAddTool());
        tools.add(new TodoDelTool());
        tools.add(new TodoOrchestrateTool());
    }

    private static void registerMcpCliTools(List<AgentTool> tools) {
        tools.add(new McpStatusTool());
        tools.add(new McpListToolsTool());
        tools.add(new McpHelpTool());
        tools.add(new McpCallBridgeTool());
        tools.add(new CliToolBridgeTool());
    }

    private static void registerDiscoveryTools(List<AgentTool> tools) {
        tools.add(new ToolSearchTool());
    }

    private static void registerRestTools(List<AgentTool> tools) {
        tools.add(new RestHelpTool());
        tools.add(new RestListToolsTool());
        tools.add(new RestStatusTool());
        tools.add(new RestCallBridgeTool());
    }

    private static void registerAgentTools(List<AgentTool> tools) {
        tools.add(new BatchTool());
        tools.add(new TaskTool());
        tools.add(new SeatQueueTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.AgentCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.AvatarCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.AgentFsTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.SkillCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.A2uiCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.RestCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.DbsCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.JobCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.McpCreateTool());
        tools.add(new com.winning.ihs.agentrt.tools.agent.ToolCreateTool());
    }

    private static void registerKnowledgeTools(List<AgentTool> tools) {
        if (!KnowledgeToolSupport.isEnabled()) {
            log.info("Skip knowledge_search registration: agentrt.rag.enabled=false");
            return;
        }
        tools.add(new KnowledgeSearchTool());
    }

    private static void registerUiTools(List<AgentTool> tools) {
        tools.add(new AskQuestionTool());
        tools.add(new AwaitSurfaceTool());
        tools.add(new DisplaySurfaceTool());
        tools.add(new A2uiTemplateInfoTool());
    }

    private static void registerDbAndJobTools(List<AgentTool> tools) {
        tools.add(new DbStatusTool());
        tools.add(new DbQueryTool());
        tools.add(new DbSchemaTool());
        tools.add(new DbHelpTool());
        tools.add(new JobScheduleTool());
        tools.add(new JobListTool());
        tools.add(new JobPauseTool());
        tools.add(new JobResumeTool());
        tools.add(new JobCancelTool());
    }

    private static void registerBaseTools(List<AgentTool> tools) {
        tools.add(new LspTool());
        tools.add(new SkillTool());
        tools.add(new InvalidTool());
    }

    public static ToolRegistry getInstance() {
        return INSTANCE;
    }

    public List<AgentTool> getBuiltinAgentTools() {
        return builtinAgentTools;
    }

    public List<ToolCallback> getBuiltinToolCallbacks() {
        return builtinToolCallbacks;
    }
}
