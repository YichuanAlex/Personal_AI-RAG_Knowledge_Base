package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DatasourceConfig;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceUserResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按数字空间 Scope 分层合并数据源：system → agent → doppel-shared → avatar（后者覆盖前者同名项）
 */
public final class DbScopeResolver {

    private static final Logger log = LoggerFactory.getLogger(DbScopeResolver.class);
    private static final String CONFIG_FILE = DbConfigLoader.CONFIG_FILENAME;

    private DbScopeResolver() {}

    public static DbScopeResult resolveForRequest() {
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId != null && !sessionId.isBlank() && WorkspaceDbService.INSTANCE != null) {
            WorkspaceDbService.INSTANCE.syncCurrentWorkspaceToSession(sessionId);
        }
        String workspaceActive = WorkspaceDbService.INSTANCE != null
                ? WorkspaceDbService.INSTANCE.getActiveDatasourceId(WorkspaceDbService.currentWorkspaceKey())
                : "";
        String sessionSelected = DbSessionPreference.getSelected(sessionId);
        String selected = workspaceActive != null && !workspaceActive.isBlank()
                ? workspaceActive
                : sessionSelected;
        return resolve(selected);
    }

    public static DbScopeResult resolve(String sessionSelected) {
        if (!BundleRuntime.isDgSpaceEnabled()) {
            return DbScopeResult.empty();
        }
        List<LayerSource> layers = collectLayerSources();
        LinkedHashMap<String, DatasourceConfig> configs = new LinkedHashMap<>();
        LinkedHashMap<String, String> purposes = new LinkedHashMap<>();
        String defaultName = null;

        for (LayerSource layer : layers) {
            try {
                Map<String, Object> root = DbConfigLoader.loadYaml(layer.path());
                Object defaultObj = root.get("default");
                if (defaultObj instanceof String s && !s.isBlank()) {
                    defaultName = s.trim();
                }
                Object datasourcesObj = root.get("datasources");
                if (!(datasourcesObj instanceof Map<?, ?> dsMap)) {
                    continue;
                }
                for (Map.Entry<?, ?> entry : dsMap.entrySet()) {
                    String name = String.valueOf(entry.getKey());
                    if (!(entry.getValue() instanceof Map<?, ?> ds)) {
                        continue;
                    }
                    if (!DbConfigLoader.isDatasourceValid(ds)) {
                        continue;
                    }
                    configs.put(name, DbConfigLoader.toDatasourceConfig(ds));
                    String purpose = stringVal(ds.get("purpose"));
                    if (purpose != null) {
                        purposes.put(name, purpose);
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to load db config from {}: {}", layer.path(), e.getMessage());
            }
        }

        if (defaultName == null && !configs.isEmpty()) {
            defaultName = configs.keySet().iterator().next();
        }

        String effective = sessionSelected;
        if (effective == null || effective.isBlank() || !configs.containsKey(effective)) {
            effective = null;
        }

        String scopeKey = layers.stream()
                .map(LayerSource::tag)
                .reduce((a, b) -> a + ">" + b)
                .orElse("none");

        return new DbScopeResult(
                Map.copyOf(configs),
                Map.copyOf(purposes),
                defaultName,
                sessionSelected,
                effective,
                scopeKey);
    }

    public static boolean hasSystemConfig() {
        if (!BundleRuntime.isDgSpaceEnabled()) {
            return false;
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        Path systemDbs = DgSpacePathResolver.systemRepo(props).resolve("dbs").resolve(CONFIG_FILE);
        return hasValidConfig(systemDbs);
    }

    public static boolean hasConfigForRequest() {
        return resolveForRequest().hasAny();
    }

    private static boolean hasValidConfig(Path path) {
        if (!Files.isRegularFile(path)) {
            return false;
        }
        try {
            Map<String, Object> root = DbConfigLoader.loadYaml(path);
            Object datasourcesObj = root.get("datasources");
            if (!(datasourcesObj instanceof Map<?, ?> dsMap) || dsMap.isEmpty()) {
                return false;
            }
            for (Map.Entry<?, ?> entry : dsMap.entrySet()) {
                if (entry.getValue() instanceof Map<?, ?> ds && DbConfigLoader.isDatasourceValid(ds)) {
                    return true;
                }
            }
        } catch (Exception e) {
            log.warn("db config check failed for {}: {}", path, e.getMessage());
        }
        return false;
    }

    private static List<LayerSource> collectLayerSources() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<LayerSource> layers = new ArrayList<>();

        Path systemRepo = DgSpacePathResolver.systemRepo(props);
        addLayerIfExists(layers, "system", systemRepo.resolve("dbs").resolve(CONFIG_FILE));
        addLayerIfExists(layers, "system", systemRepo.resolve(CONFIG_FILE));

        DgSpaceSpaceRef ref = RequestCtx.currentDgSpaceRef();
        String agentId = ref != null ? ref.agentDirId() : null;
        String avatarId = ref != null ? ref.avatarDir() : null;
        String userCode = resolveUserCode(ref);

        if (agentId != null && !agentId.isBlank()) {
            Path agentConfig = DgSpacePathResolver.agentDotAgentDir(props, agentId.trim())
                    .resolve("dbs").resolve(CONFIG_FILE);
            addLayerIfExists(layers, "agent:" + agentId.trim(), agentConfig);
        }

        if (userCode != null && !userCode.isBlank()) {
            Path userRepo = DgSpacePathResolver.doppelUserRepo(props, userCode);
            Path shared = DgSpacePathResolver.userSharedDir(userRepo);
            addLayerIfExists(layers, "doppel-shared", shared.resolve("dbs").resolve(CONFIG_FILE));
            addLayerIfExists(layers, "doppel-shared", shared.resolve(DgSpacePathResolver.AGENT_CONFIG_DIR)
                    .resolve("dbs").resolve(CONFIG_FILE));
        }

        if (userCode != null && !userCode.isBlank() && avatarId != null && !avatarId.isBlank()) {
            Path avatarConfig = DgSpacePathResolver.avatarDotAgentDir(
                    DgSpacePathResolver.doppelUserRepo(props, userCode), avatarId.trim())
                    .resolve("dbs").resolve(CONFIG_FILE);
            addLayerIfExists(layers, "avatar:" + avatarId.trim(), avatarConfig);
        }

        return layers;
    }

    private static String resolveUserCode(DgSpaceSpaceRef ref) {
        if (ref != null && ref.ownerUserId() != null && !ref.ownerUserId().isBlank()) {
            return DgSpaceUserResolver.resolveUserCode(ref.ownerUserId());
        }
        String userId = RequestCtx.currentUserId();
        if (userId != null && !userId.isBlank()) {
            return DgSpaceUserResolver.resolveUserCode(userId);
        }
        return null;
    }

    private static void addLayerIfExists(List<LayerSource> layers, String tag, Path path) {
        if (Files.isRegularFile(path)) {
            layers.add(new LayerSource(tag, path));
        }
    }

    private static String stringVal(Object obj) {
        return obj == null ? null : String.valueOf(obj).trim();
    }

    private record LayerSource(String tag, Path path) {}
}
