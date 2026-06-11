package com.winning.ihs.agentrt.chat.dispatch;

import java.util.List;

/** 命令定义 — 对应 TS Preset.InfoType */
public class CmdDefintion {
    private String name;
    private String description;
    private String agent;
    private String model;
    private String source;
    private String template;
    private Boolean subtask;
    private List<String> hints;

    public CmdDefintion() { }

    public String getName() { return name; }

    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }

    public void setDescription(String description) { this.description = description; }

    public String getAgent() { return agent; }

    public void setAgent(String agent) { this.agent = agent; }

    public String getModel() { return model; }

    public void setModel(String model) { this.model = model; }

    public String getSource() { return source; }

    public void setSource(String source) { this.source = source; }

    public String getTemplate() { return template; }

    public void setTemplate(String template) { this.template = template; }

    public Boolean getSubtask() { return subtask; }

    public void setSubtask(Boolean subtask) { this.subtask = subtask; }

    public List<String> getHints() { return hints; }

    public void setHints(List<String> hints) { this.hints = hints; }

    public static CmdDefBuilder builder() { return new CmdDefBuilder(); }
}
