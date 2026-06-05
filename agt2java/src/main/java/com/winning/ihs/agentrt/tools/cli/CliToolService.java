package com.winning.ihs.agentrt.tools.cli;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.resource.ResourceRoot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数字空间 CLI / 脚本工具目录 — 扫描、去重、注册 ToolCallback。
 */
@Service
public class CliToolService {

    public static volatile CliToolService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CliToolService.class);

    private final Map<String, CliToolEntry> entriesByExpose = new ConcurrentHashMap<>();
    private volatile List<ToolCallback> toolCallbacks = List.of();

    public CliToolService() {
        INSTANCE = this;
    }

    public synchronized void refresh(List<ResourceRoot> roots) {
        List<BundleConfig> bundles = AgentRTProp.INSTANCE.getBundles();
        List<CliToolEntry> scanned = CliToolScanner.scanAll(roots, bundles);
        applyEntries(scanned);
    }

    public synchronized void refreshAll() {
        applyEntries(CliToolScanner.scanConfiguredWorkspace());
    }

    private void applyEntries(List<CliToolEntry> scanned) {
        entriesByExpose.clear();
        for (CliToolEntry entry : scanned) {
            entriesByExpose.put(entry.exposeAs(), entry);
        }
        List<ToolCallback> callbacks = new ArrayList<>();
        for (CliToolEntry entry : scanned) {
            callbacks.add(new CliToolCallback(entry));
        }
        toolCallbacks = List.copyOf(callbacks);
        log.info("CLI tools catalog refreshed: {} tool(s) from digital space / bundles", scanned.size());
    }

    public int getToolCount() {
        return entriesByExpose.size();
    }

    public List<CliToolEntry> getEntries() {
        return List.copyOf(entriesByExpose.values());
    }

    public Optional<CliToolEntry> findByExposeAs(String exposeAs) {
        if (exposeAs == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(entriesByExpose.get(exposeAs));
    }

    public List<ToolCallback> getToolCallbacks() {
        return toolCallbacks;
    }

    public String execute(String exposeAs, Map<String, Object> args) {
        CliToolEntry entry = entriesByExpose.get(exposeAs);
        if (entry == null) {
            return "{\"success\":false,\"error\":\"CLI tool not found: " + exposeAs + "\"}";
        }
        return CliToolExecutor.execute(entry, args);
    }

    public String help(String exposeAs, boolean toolLevel) {
        CliToolEntry entry = entriesByExpose.get(exposeAs);
        if (entry == null) {
            return "CLI tool not found: " + exposeAs;
        }
        return CliToolExecutor.fetchHelp(entry, toolLevel);
    }
}
