package com.winning.ihs.agentrt.mcp.server;

import com.winning.ihs.agentrt.mcp.tfs.TfsGitMcpTools;
import com.winning.ihs.agentrt.mcp.tfs.TfsTfvcAdminMcpTools;
import com.winning.ihs.agentrt.mcp.tfs.TfsWorkItemMcpTools;
import com.winning.ihs.agentrt.mcp.tfs.TfsWriteMcpTools;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class TfsMcpToolBeans {

    private final TfsWorkItemMcpTools workItemTools;
    private final TfsWriteMcpTools writeTools;
    private final TfsGitMcpTools gitTools;
    private final TfsTfvcAdminMcpTools tfvcAdminTools;

    public TfsMcpToolBeans(
            TfsWorkItemMcpTools workItemTools,
            TfsWriteMcpTools writeTools,
            TfsGitMcpTools gitTools,
            TfsTfvcAdminMcpTools tfvcAdminTools) {
        this.workItemTools = workItemTools;
        this.writeTools = writeTools;
        this.gitTools = gitTools;
        this.tfvcAdminTools = tfvcAdminTools;
    }

    public List<Object> handlers() {
        return List.of(workItemTools, writeTools, gitTools, tfvcAdminTools);
    }
}
