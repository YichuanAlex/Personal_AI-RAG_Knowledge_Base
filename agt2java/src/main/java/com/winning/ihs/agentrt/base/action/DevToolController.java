package com.winning.ihs.agentrt.base.action;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentrt.base.model.Result;

/**
 * 开发工具状态路由（LSP / Formatter）— 从 RootController 拆分。
 *
 * 挂载在 /agentrt，提供 LSP 服务器状态和代码格式化器状态查询。
 */
@RestController
@RequestMapping("/")
public class DevToolController {

    /**
     * GET /lsp — 获取 LSP 服务器状态
     * 对齐 TS: LSP.status() → LSP.Status[]
     */
    @GetMapping("/lsp")
    public Result<List<Map<String, Object>>> getLspStatus() {
        return Result.success(List.of());
    }

    /**
     * GET /formatter — 获取 Formatter 状态
     * 对齐 TS: FormaterService.status() → StatusSchema[]
     */
    @GetMapping("/formatter")
    public Result<List<Map<String, Object>>> getFormatterStatus() {
        List<Map<String, Object>> formatters = new ArrayList<>();

        // 内置支持的格式化语言列表
        String[] supportedLangs = {"json", "xml", "html", "css", "markdown", "java", "python", "typescript"};
        // 为每种语言构建格式化器状态信息
        for (String lang : supportedLangs) {
            Map<String, Object> status = new LinkedHashMap<>();
            status.put("id", "builtin-" + lang);
            status.put("name", lang + " formatter");
            status.put("available", true);
            status.put("languages", List.of(lang));
            formatters.add(status);
        }

        return Result.success(formatters);
    }
}