package com.winning.ihs.agentrt.base.agtdto;

/**
 * 会话数据源切换请求
 */
public class SessionDatasourceRequest {
    private String selected;

    public SessionDatasourceRequest() {}

    public String getSelected() { return selected; }
    public void setSelected(String selected) { this.selected = selected; }
}
