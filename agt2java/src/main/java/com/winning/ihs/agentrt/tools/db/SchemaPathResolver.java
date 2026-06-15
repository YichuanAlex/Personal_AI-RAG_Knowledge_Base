package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceUserResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 按数字空间 Scope 层解析表模型 MD：dbs/{datasourceName}/*.md
 * 上层同名域文件覆盖下层。
 */
public final class SchemaPathResolver {

    private static final Logger log = LoggerFactory.getLogger(SchemaPathResolver.class);

    private SchemaPathResolver() {}

    public static boolean hasAnySchemaFiles(DbScopeResult scope) {
        if (scope == null || !scope.hasAny()) {
            return false;
        }
        for (String dsName : scope.datasources().keySet()) {
            if (!resolveDomainFiles(scope, dsName).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static Map<String, Path> resolveDomainFiles(DbScopeResult scope, String datasourceName) {
        LinkedHashMap<String, Path> merged = new LinkedHashMap<>();
        if (!BundleRuntime.isDgSpaceEnabled() || datasourceName == null || datasourceName.isBlank()) {
            return merged;
        }
        for (Path layerBase : collectSchemaLayerBases()) {
            Path dsDir = layerBase.resolve(datasourceName.trim());
            if (!Files.isDirectory(dsDir)) {
                continue;
            }
            try (Stream<Path> stream = Files.list(dsDir)) {
                stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".md"))
                        .forEach(p -> merged.put(domainStem(p), p.toAbsolutePath().normalize()));
            } catch (IOException e) {
                log.warn("Failed to list schema dir {}: {}", dsDir, e.getMessage());
            }
        }
        return merged;
    }

    public static Path findTablePath(DbScopeResult scope, String datasourceName, String tableName, String domainHint) {
        Map<String, Path> domains = resolveDomainFiles(scope, datasourceName);
        if (domains.isEmpty() || tableName == null || tableName.isBlank()) {
            return null;
        }
        String target = tableName.trim().toUpperCase();
        if (domainHint != null && !domainHint.isBlank()) {
            Path hinted = domains.get(domainHint.trim());
            if (hinted != null) {
                for (SchemaMdParser.TableHeader h : SchemaMdParser.parseTableHeaders(hinted)) {
                    if (target.equals(h.tableName())) {
                        return hinted;
                    }
                }
            }
        }
        List<Path> matches = new ArrayList<>();
        for (Path mdPath : domains.values()) {
            for (SchemaMdParser.TableHeader h : SchemaMdParser.parseTableHeaders(mdPath)) {
                if (target.equals(h.tableName())) {
                    matches.add(mdPath);
                }
            }
        }
        if (matches.size() == 1) {
            return matches.get(0);
        }
        return null;
    }

    private static String domainStem(Path mdPath) {
        String name = mdPath.getFileName().toString();
        if (name.endsWith(".md")) {
            return name.substring(0, name.length() - 3);
        }
        return name;
    }

    private static List<Path> collectSchemaLayerBases() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        List<Path> bases = new ArrayList<>();

        Path systemRepo = DgSpacePathResolver.systemRepo(props);
        addDirIfExists(bases, systemRepo.resolve("dbs"));

        DgSpaceSpaceRef ref = RequestCtx.currentDgSpaceRef();
        String agentId = ref != null ? ref.agentDirId() : null;
        String avatarId = ref != null ? ref.avatarDir() : null;
        String userCode = resolveUserCode(ref);

        if (agentId != null && !agentId.isBlank()) {
            addDirIfExists(bases, DgSpacePathResolver.agentDotAgentDir(props, agentId.trim()).resolve("dbs"));
        }

        if (userCode != null && !userCode.isBlank()) {
            Path userRepo = DgSpacePathResolver.doppelUserRepo(props, userCode);
            Path shared = DgSpacePathResolver.userSharedDir(userRepo);
            addDirIfExists(bases, shared.resolve("dbs"));
            addDirIfExists(bases, shared.resolve(DgSpacePathResolver.AGENT_CONFIG_DIR).resolve("dbs"));
        }

        if (userCode != null && !userCode.isBlank() && avatarId != null && !avatarId.isBlank()) {
            addDirIfExists(bases, DgSpacePathResolver.avatarDotAgentDir(
                    DgSpacePathResolver.doppelUserRepo(props, userCode), avatarId.trim()).resolve("dbs"));
        }

        return bases;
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

    private static void addDirIfExists(List<Path> bases, Path path) {
        if (Files.isDirectory(path)) {
            bases.add(path);
        }
    }
}
