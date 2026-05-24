package com.winning.ihs.agentrt.sess.state;


/**
 * 会话预设定义 — 对应 TS 侧的 session/preset/Preset.ts。
 * 预设允许使用预配置的代理、模型、提示模板和工作目录来创建会话。
 */
// 会话预设定义，对应 TS 侧的 session/preset/Preset.ts，允许使用预配置的设置来创建会话
public class Preset {

    /** 预设名称/标识 */
    // 预设名称/标识符
    private String name;

    /** 此预设创建的会话默认使用的代理 */
    // 此预设创建的会话默认使用的代理标识
    private String agent;

    /** 此预设创建的会话默认使用的模型 */
    // 此预设创建的会话默认使用的模型标识
    private String model;

    /** 初始提示模板 */
    // 初始提示模板内容
    private String prompt;

    /** 工作目录覆盖 */
    // 工作目录覆盖路径
    private String directory;

    /** 预设描述 */
    // 预设描述说明
    private String description;

    /** 是否在界面中隐藏此预设 */
    // 是否在界面中隐藏此预设，默认为 false
    private Boolean hidden = false;


    public Preset() { }

    public Preset(String name) {
        this.name = name;
    }

    // Getter/Setter 方法
    public String getName() { return this.name; }
    public void setName(String name) { this.name = name; }
    public String getAgent() { return this.agent; }
    public void setAgent(String agent) { this.agent = agent; }
    public String getModel() { return this.model; }
    public void setModel(String model) { this.model = model; }
    public String getPrompt() { return this.prompt; }
    public void setPrompt(String prompt) { this.prompt = prompt; }
    public String getDirectory() { return this.directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getDescription() { return this.description; }
    public void setDescription(String description) { this.description = description; }
    public Boolean getHidden() { return this.hidden; }
    public void setHidden(Boolean hidden) { this.hidden = hidden; }

}