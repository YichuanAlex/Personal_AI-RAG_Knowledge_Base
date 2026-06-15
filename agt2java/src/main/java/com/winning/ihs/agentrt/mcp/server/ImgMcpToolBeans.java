package com.winning.ihs.agentrt.mcp.server;

import com.winning.ihs.agentrt.mcp.img.ImgRecognizeTool;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ImgMcpToolBeans {

    private final ImgRecognizeTool imgRecognizeTool;

    public ImgMcpToolBeans(ImgRecognizeTool imgRecognizeTool) {
        this.imgRecognizeTool = imgRecognizeTool;
    }

    public List<Object> handlers() {
        return List.of(imgRecognizeTool);
    }
}
