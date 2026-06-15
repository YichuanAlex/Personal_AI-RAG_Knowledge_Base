package com.winning.ihs.agentrt.mcp.server;

import com.winning.ihs.agentrt.mcp.tdx.TdxFinanceTool;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class TdxMcpToolBeans {

    private final TdxFinanceTool tdxFinanceTool;

    public TdxMcpToolBeans(TdxFinanceTool tdxFinanceTool) {
        this.tdxFinanceTool = tdxFinanceTool;
    }

    public List<Object> handlers() {
        return List.of(tdxFinanceTool);
    }
}
