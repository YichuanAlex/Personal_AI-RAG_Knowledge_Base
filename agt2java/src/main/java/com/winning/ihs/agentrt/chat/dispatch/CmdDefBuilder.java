package com.winning.ihs.agentrt.chat.dispatch;

import java.util.List;

public class CmdDefBuilder {
    private String name;
    private String description;
    private String agent;
    private String model;
    private String source;
    private String template;
    private Boolean subtask;
    private List<String> hints;

    public CmdDefBuilder name(String name) { this.name = name; return this; }

    public CmdDefBuilder description(String description) { this.description = description; return this; }

    public CmdDefBuilder agent(String agent) { this.agent = agent; return this; }

    public CmdDefBuilder model(String model) { this.model = model; return this; }

    public CmdDefBuilder source(String source) { this.source = source; return this; }

    public CmdDefBuilder template(String template) { this.template = template; return this; }

    public CmdDefBuilder subtask(Boolean subtask) { this.subtask = subtask; return this; }

    public CmdDefBuilder hints(List<String> hints) { this.hints = hints; return this; }

    public CmdDefintion build() {
        CmdDefintion def = new CmdDefintion();
        def.setName(name);
        def.setDescription(description);
        def.setAgent(agent);
        def.setModel(model);
        def.setSource(source);
        def.setTemplate(template);
        def.setSubtask(subtask);
        def.setHints(hints);
        return def;
    }
}
