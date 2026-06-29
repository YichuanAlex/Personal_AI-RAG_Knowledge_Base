package com.winning.ihs.agentrt.mcp.server;

import com.winning.ihs.agentrt.mcp.mail.MailReadTool;
import com.winning.ihs.agentrt.mcp.mail.MailSendTool;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MailMcpToolBeans {

    private final MailReadTool readTool;
    private final MailSendTool sendTool;

    public MailMcpToolBeans(MailReadTool readTool, MailSendTool sendTool) {
        this.readTool = readTool;
        this.sendTool = sendTool;
    }

    public List<Object> handlers() {
        return List.of(readTool, sendTool);
    }
}
