package com.winning.ihs.agentrt.base.agtdto;

import com.winning.ihs.agentrt.base.model.ProjectInfo;

/**
    * 项目更新请求 — 包含名称、图标和命令配置
 */
public class ProjectUpdateRequest {
    private String name;
    private ProjectInfo.Icon icon;
    private ProjectInfo.Commands commands;

    public ProjectUpdateRequest() { }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public ProjectInfo.Icon getIcon() { return icon; }
    public void setIcon(ProjectInfo.Icon icon) { this.icon = icon; }
    public ProjectInfo.Commands getCommands() { return commands; }
    public void setCommands(ProjectInfo.Commands commands) { this.commands = commands; }
}
