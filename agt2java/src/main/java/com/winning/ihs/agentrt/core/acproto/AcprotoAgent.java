package com.winning.ihs.agentrt.core.acproto;


import java.util.List;

/**
 * ACP agent definition — mirrors TS agent/acproto/AcprotoAgent.ts.
 * Defines an agent that can be accessed via the Agent Client Protocol.
 */
public class AcprotoAgent {

    /** 智能体名称（如 "claude"、"code-assist"） */
    private String name;

    /** 系统提示词 */
    private String prompt;

    /** 交互模式："editor"、"terminal"、"sidebar" */
    private String mode;

    /** 智能体支持的能力字符串列表 */
    private List<String> capabilities;

    public AcprotoAgent() { }

    public AcprotoAgent(String name, String prompt, String mode, List<String> capabilities) {
        this.name = name;
        this.prompt = prompt;
        this.mode = mode;
        this.capabilities = capabilities;
    }

    public String getName() { return this.name; }
    public void setName(String name) { this.name = name; }
    public String getPrompt() { return this.prompt; }
    public void setPrompt(String prompt) { this.prompt = prompt; }
    public String getMode() { return this.mode; }
    public void setMode(String mode) { this.mode = mode; }
    public List<String> getCapabilities() { return this.capabilities; }
    public void setCapabilities(List<String> capabilities) { this.capabilities = capabilities; }

    public static Builder builder() { return new Builder(); }

    public static class Builder {
        private String name;
        private String prompt;
        private String mode;
        private List<String> capabilities;

        public Builder name(String name) { this.name = name; return this; }
        public Builder prompt(String prompt) { this.prompt = prompt; return this; }
        public Builder mode(String mode) { this.mode = mode; return this; }
        public Builder capabilities(List<String> capabilities) { this.capabilities = capabilities; return this; }
        public AcprotoAgent build() { return new AcprotoAgent(name, prompt, mode, capabilities); }
    }
}