package com.winning.ihs.agentrt.core.webpty;

import com.winning.ihs.agentrt.base.service.PtySession;
import com.winning.ihs.agentrt.base.service.WebPtyService;

import java.util.Map;

/**
    * WebPTY 门面
    * 是终端操作的中央门面：
    * - 创建、连接、断开、调整大小 PTY 会话
    * Java 版：委托 WebPtyService 执行实际操作
    * 此类提供 1:1 结构对齐
 */
public class WebPty {

    public WebPty() { INSTANCE = this; }
    public static volatile WebPty INSTANCE;

    /**
        * 创建 PTY 会话
     */
    public PtySession create(String sessionID, Map<String, Object> config) {
        return WebPtyService.INSTANCE.createSession(sessionID, config);
    }

    /**
        * 发送输入到 PTY
     */

    public void write(String sessionID, String input) {
        WebPtyService.INSTANCE.writeToSession(sessionID, input);
    }

    /**
        * 调整 PTY 终端大小
     */
    public void resize(String sessionID, int cols, int rows) {
        WebPtyService.INSTANCE.resizeSession(sessionID, cols, rows);
    }

    /**
        * 终止 PTY 会话
     */
    public void kill(String sessionID) {
        WebPtyService.INSTANCE.closeSession(sessionID);
    }
}