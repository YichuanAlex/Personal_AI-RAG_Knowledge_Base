package com.winning.ihs.agentic.modules.dgspace;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 本地智能体/分身 — 资源池 catalog、bind/unbind、头像上传。
 */
@Service
public class DgspaceLocalResourceService {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalResourceService.class);
    private static final long AVATAR_MAX_BYTES = 2L * 1024 * 1024;
    private static final Set<String> AVATAR_EXTENSIONS = Set.of("png", "jpg", "jpeg", "webp", "svg");
    private static final String ASSET_API_PREFIX = "/agentrt/dgspace/asset?path=";

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;
    private final DgspaceLocalAgentConfigService configService;

    public DgspaceLocalResourceService(GitDspaceSyncProperties props,
                                       DgspaceLocalAgentConfigService configService,
                                       @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.configService = configService;
        this.dgspaceRepoRoot = Path.of(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public record ResourcePoolItem(
            String name,
            String source,
            String sourceLabel
    ) {}

    public record ResourceCatalog(
            String resourceType,
            List<String> bound,
            List<ResourcePoolItem> pool
    ) {}

    public record ResourceBindRequest(
            String kind,
            String id,
            String userCode,
            String resourceType,
            String name,
            String source
    ) {}

    public record ResourceUnbindRequest(
            String kind,
            String id,
            String userCode,
            String resourceType,
            String name
    ) {}

    public record AvatarUploadResult(
            String appearancePath,
            String avatarUrl,
            String fileName
    ) {}

    public ResourceCatalog listCatalog(String kind, String id, String userCode, String resourceType) throws IOException {
        Path dotAgent = resolveDotAgent(kind, id, userCode);
        assertWritable(dotAgent);
        String type = normalizeResourceType(resourceType);
        List<String> bound = listBoundNames(dotAgent, type);
        Set<String> boundSet = new LinkedHashSet<>(bound);
        List<ResourcePoolItem> pool = new ArrayList<>();
        for (ResourcePoolItem item : listPoolItems(type, userCode)) {
            if (!boundSet.contains(item.name())) {
                pool.add(item);
            }
        }
        return new ResourceCatalog(type, bound, pool);
    }

    public List<String> bindResource(ResourceBindRequest request) throws IOException {
        Path dotAgent = resolveDotAgent(request.kind(), request.id(), request.userCode());
        assertWritable(dotAgent);
        String type = normalizeResourceType(request.resourceType());
        String name = sanitizeResourceName(request.name());
        if (name == null) {
            throw new IllegalArgumentException("非法的资源名称");
        }
        Path source = resolvePoolSource(type, name, request.source(), request.userCode());
        if (source == null || !Files.exists(source)) {
            throw new IllegalArgumentException("资源池不存在: " + name);
        }
        Path target = resolveBindTarget(dotAgent, type, name, source);
        if (Files.exists(target)) {
            throw new IllegalArgumentException("已绑定: " + name);
        }
        if (Files.isDirectory(source)) {
            copyRecursive(source, target);
        } else {
            Files.createDirectories(target.getParent());
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return listBoundNames(dotAgent, type);
    }

    public List<String> unbindResource(ResourceUnbindRequest request) throws IOException {
        Path dotAgent = resolveDotAgent(request.kind(), request.id(), request.userCode());
        assertWritable(dotAgent);
        String type = normalizeResourceType(request.resourceType());
        String name = sanitizeResourceName(request.name());
        if (name == null) {
            throw new IllegalArgumentException("非法的资源名称");
        }
        Path target = resolveBoundPath(dotAgent, type, name);
        if (target == null || !Files.exists(target)) {
            throw new IllegalArgumentException("未绑定: " + name);
        }
        deleteRecursive(target);
        return listBoundNames(dotAgent, type);
    }

    public AvatarUploadResult uploadAvatar(String kind, String id, String userCode, MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择头像文件");
        }
        if (file.getSize() > AVATAR_MAX_BYTES) {
            throw new IllegalArgumentException("头像不能超过 2MB");
        }
        Path dotAgent = resolveDotAgent(kind, id, userCode);
        assertWritable(dotAgent);
        if (!"avatar".equalsIgnoreCase(kind)) {
            throw new IllegalArgumentException("仅分身支持头像上传");
        }

        String ext = resolveAvatarExtension(file);
        Path personDir = dotAgent.resolve("person");
        Files.createDirectories(personDir);
        clearOldAvatarFiles(personDir);

        String fileName = "avatar." + ext;
        Path avatarFile = personDir.resolve(fileName);
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, avatarFile, StandardCopyOption.REPLACE_EXISTING);
        }

        String appearancePath = ".agent/person/" + fileName;
        Path agentMd = dotAgent.resolve("agent.md");
        configService.updateAgentMdAppearance(agentMd, appearancePath);

        Path ownerRoot = dotAgent.getParent();
        String repoRelative = dgspaceRepoRoot.relativize(avatarFile.toAbsolutePath().normalize()).toString().replace('\\', '/');
        String avatarUrl = ASSET_API_PREFIX + java.net.URLEncoder.encode(repoRelative, StandardCharsets.UTF_8);

        return new AvatarUploadResult(appearancePath, avatarUrl, fileName);
    }

    public DgspaceLocalAgentConfigService.ResourceBindings scanBindings(Path dotAgent) {
        return new DgspaceLocalAgentConfigService.ResourceBindings(
                listBoundNames(dotAgent, "skills"),
                listBoundNames(dotAgent, "tools"),
                listBoundNames(dotAgent, "mcp"),
                listBoundNames(dotAgent, "a2ui")
        );
    }

    public String resolveAvatarAssetUrl(Path ownerRoot, String appearancePath) {
        if (appearancePath == null || appearancePath.isBlank() || ownerRoot == null) {
            return null;
        }
        String relative = appearancePath.trim();
        if (relative.startsWith("./")) {
            relative = relative.substring(2);
        }
        while (relative.startsWith("/")) {
            relative = relative.substring(1);
        }
        if (relative.startsWith(".agent/")) {
            Path file = ownerRoot.resolve(relative).normalize();
            if (!Files.isRegularFile(file)) {
                return null;
            }
            String repoRelative = dgspaceRepoRoot.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
            if (repoRelative.startsWith("..")) {
                return null;
            }
            return ASSET_API_PREFIX + java.net.URLEncoder.encode(repoRelative, StandardCharsets.UTF_8);
        }
        return null;
    }

    private List<ResourcePoolItem> listPoolItems(String type, String userCode) throws IOException {
        List<ResourcePoolItem> items = new ArrayList<>();
        if ("skills".equals(type)) {
            appendSkillPool(items, dgspaceSystemRoot().resolve("skills"), "system", "公共技能");
            if (userCode != null && !userCode.isBlank()) {
                appendSkillPool(items, dgspaceDoppelUserRoot(userCode).resolve("shared").resolve("skills"),
                        "shared", "个人共享");
            }
            return items;
        }
        if ("tools".equals(type)) {
            appendToolPool(items, dgspaceSystemRoot().resolve("tools"), "system", "公共工具");
            return items;
        }
        if ("mcp".equals(type)) {
            appendMcpPool(items, dgspaceSystemRoot().resolve("mcp"), "system", "公共 MCP");
            return items;
        }
        if ("a2ui".equals(type)) {
            appendA2uiPool(items, dgspaceSystemRoot().resolve("a2ui"), "system", "公共 A2UI");
        }
        return items;
    }

    private void appendSkillPool(List<ResourcePoolItem> items, Path root, String source, String label) throws IOException {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                    .filter(p -> Files.isRegularFile(p.resolve("SKILL.md")))
                    .map(p -> p.getFileName().toString())
                    .filter(name -> !name.startsWith("."))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(name -> items.add(new ResourcePoolItem(name, source, label)));
        }
    }

    private void appendToolPool(List<ResourcePoolItem> items, Path root, String source, String label) throws IOException {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                    .filter(p -> Files.isRegularFile(p.resolve("tool.yaml")))
                    .map(p -> p.getFileName().toString())
                    .filter(name -> !name.startsWith("."))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(name -> items.add(new ResourcePoolItem(name, source, label)));
        }
    }

    private void appendMcpPool(List<ResourcePoolItem> items, Path root, String source, String label) throws IOException {
        if (!Files.isDirectory(root)) {
            return;
        }
        Path yaml = root.resolve("mcp.yaml");
        if (Files.isRegularFile(yaml)) {
            items.add(new ResourcePoolItem("mcp.yaml", source, label));
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> !name.startsWith("."))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(name -> items.add(new ResourcePoolItem(name, source, label)));
        }
    }

    private void appendA2uiPool(List<ResourcePoolItem> items, Path root, String source, String label) throws IOException {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .map(p -> stripJsonExtension(p.getFileName().toString()))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(name -> items.add(new ResourcePoolItem(name, source, label)));
        }
    }

    private List<String> listBoundNames(Path dotAgent, String type) {
        Path root = dotAgent.resolve(type.equals("skills") ? "skills" : type.equals("tools") ? "tools" : type.equals("mcp") ? "mcp" : "a2ui");
        if (!Files.isDirectory(root) && !Files.exists(root)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        if ("a2ui".equals(type)) {
            if (Files.isDirectory(root)) {
                try (Stream<Path> stream = Files.list(root)) {
                    stream.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                            .map(p -> stripJsonExtension(p.getFileName().toString()))
                            .sorted(String.CASE_INSENSITIVE_ORDER)
                            .forEach(names::add);
                } catch (IOException e) {
                    log.warn("List a2ui bindings failed: {}", e.getMessage());
                }
            }
            return List.copyOf(names);
        }
        if ("mcp".equals(type)) {
            Path yaml = root.resolve("mcp.yaml");
            if (Files.isRegularFile(yaml)) {
                names.add("mcp.yaml");
            }
            if (Files.isDirectory(root)) {
                try (Stream<Path> stream = Files.list(root)) {
                    stream.filter(Files::isDirectory)
                            .map(p -> p.getFileName().toString())
                            .filter(name -> !name.startsWith("."))
                            .sorted(String.CASE_INSENSITIVE_ORDER)
                            .forEach(names::add);
                } catch (IOException e) {
                    log.warn("List mcp bindings failed: {}", e.getMessage());
                }
            }
            return List.copyOf(names);
        }
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(root)) {
            stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> !name.startsWith("."))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(names::add);
        } catch (IOException e) {
            log.warn("List {} bindings failed: {}", type, e.getMessage());
        }
        return List.copyOf(names);
    }

    private Path resolvePoolSource(String type, String name, String source, String userCode) {
        String normalizedSource = source != null ? source.trim().toLowerCase(Locale.ROOT) : "system";
        if ("skills".equals(type)) {
            if ("shared".equals(normalizedSource)) {
                String safeUser = sanitizeId(userCode);
                if (safeUser == null) {
                    return null;
                }
                return dgspaceDoppelUserRoot(safeUser).resolve("shared").resolve("skills").resolve(name);
            }
            return dgspaceSystemRoot().resolve("skills").resolve(name);
        }
        if ("tools".equals(type)) {
            return dgspaceSystemRoot().resolve("tools").resolve(name);
        }
        if ("mcp".equals(type)) {
            if ("mcp.yaml".equals(name)) {
                return dgspaceSystemRoot().resolve("mcp").resolve("mcp.yaml");
            }
            return dgspaceSystemRoot().resolve("mcp").resolve(name);
        }
        if ("a2ui".equals(type)) {
            return resolveA2uiFile(dgspaceSystemRoot().resolve("a2ui"), name);
        }
        return null;
    }

    private Path resolveBindTarget(Path dotAgent, String type, String name, Path source) {
        if ("a2ui".equals(type)) {
            String fileName = source.getFileName().toString();
            return dotAgent.resolve("a2ui").resolve(fileName);
        }
        if ("mcp".equals(type) && "mcp.yaml".equals(name)) {
            return dotAgent.resolve("mcp").resolve("mcp.yaml");
        }
        return dotAgent.resolve(type).resolve(name);
    }

    private Path resolveBoundPath(Path dotAgent, String type, String name) {
        if ("a2ui".equals(type)) {
            Path direct = dotAgent.resolve("a2ui").resolve(name + ".json");
            if (Files.exists(direct)) {
                return direct;
            }
            return dotAgent.resolve("a2ui").resolve(name);
        }
        if ("mcp".equals(type) && "mcp.yaml".equals(name)) {
            return dotAgent.resolve("mcp").resolve("mcp.yaml");
        }
        return dotAgent.resolve(type).resolve(name);
    }

    private static Path resolveA2uiFile(Path root, String name) {
        Path direct = root.resolve(name);
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        Path withJson = root.resolve(name + ".json");
        if (Files.isRegularFile(withJson)) {
            return withJson;
        }
        if (Files.isDirectory(root)) {
            try (Stream<Path> stream = Files.list(root)) {
                return stream.filter(Files::isRegularFile)
                        .filter(p -> stripJsonExtension(p.getFileName().toString()).equals(name))
                        .findFirst()
                        .orElse(null);
            } catch (IOException ignored) {
            }
        }
        return null;
    }

    private Path resolveDotAgent(String kind, String id, String userCode) {
        Path target = resolveTarget(kind, id, userCode);
        if (target == null || !Files.isDirectory(target)) {
            throw new IllegalArgumentException("配置不存在");
        }
        Path dotAgent = target.resolve(".agent");
        if (!Files.isDirectory(dotAgent)) {
            throw new IllegalArgumentException(".agent 目录不存在");
        }
        return dotAgent.toAbsolutePath().normalize();
    }

    private Path resolveTarget(String kind, String id, String userCode) {
        String safeId = sanitizeId(id);
        if (safeId == null) {
            return null;
        }
        if ("avatar".equalsIgnoreCase(kind)) {
            String safeUser = sanitizeId(userCode);
            if (safeUser == null) {
                return null;
            }
            return dgspaceDoppelUserRoot(safeUser).resolve(safeId).toAbsolutePath().normalize();
        }
        if ("agent".equalsIgnoreCase(kind)) {
            return dgspaceAgentsRoot().resolve(safeId).toAbsolutePath().normalize();
        }
        return null;
    }

    private Path dgspaceAgentsRoot() {
        return dgspaceRepoRoot.resolve(props.getAgents().getLocal());
    }

    private void assertWritable(Path dotAgent) {
        if (Files.exists(dotAgent.resolve(".synced-from"))) {
            throw new IllegalArgumentException("来自中心召唤的智能体/分身不可编辑");
        }
    }

    private static String normalizeResourceType(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("resourceType 不能为空");
        }
        String type = raw.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("skills", "tools", "mcp", "a2ui").contains(type)) {
            throw new IllegalArgumentException("不支持的 resourceType: " + raw);
        }
        return type;
    }

    private static String sanitizeResourceName(String raw) {
        if (raw == null) {
            return null;
        }
        String name = raw.trim();
        if (name.isEmpty() || name.contains("..") || name.contains("/") || name.contains("\\")) {
            return null;
        }
        return name;
    }

    private static String sanitizeId(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty() || s.contains("..") || s.contains("/") || s.contains("\\") || s.startsWith(".")) {
            return null;
        }
        return s;
    }

    private static String stripJsonExtension(String fileName) {
        return fileName.toLowerCase(Locale.ROOT).endsWith(".json")
                ? fileName.substring(0, fileName.length() - 5)
                : fileName;
    }

    private static String resolveAvatarExtension(MultipartFile file) {
        String original = file.getOriginalFilename();
        String ext = "";
        if (original != null && original.contains(".")) {
            ext = original.substring(original.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        }
        if (ext.isBlank()) {
            String contentType = file.getContentType();
            if ("image/png".equals(contentType)) ext = "png";
            else if ("image/jpeg".equals(contentType)) ext = "jpg";
            else if ("image/webp".equals(contentType)) ext = "webp";
            else if ("image/svg+xml".equals(contentType)) ext = "svg";
        }
        if (!AVATAR_EXTENSIONS.contains(ext)) {
            throw new IllegalArgumentException("仅支持 PNG/JPG/WebP/SVG");
        }
        return ext;
    }

    private static void clearOldAvatarFiles(Path personDir) throws IOException {
        if (!Files.isDirectory(personDir)) {
            return;
        }
        try (Stream<Path> stream = Files.list(personDir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.startsWith("avatar.");
                    })
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException e) {
                            log.warn("Delete old avatar failed: {}", p);
                        }
                    });
        }
    }

    private static void copyRecursive(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new java.nio.file.SimpleFileVisitor<>() {
            @Override
            public java.nio.file.FileVisitResult preVisitDirectory(Path dir, java.nio.file.attribute.BasicFileAttributes attrs)
                    throws IOException {
                String name = dir.getFileName().toString();
                if (name.equals(".git")) {
                    return java.nio.file.FileVisitResult.SKIP_SUBTREE;
                }
                Path dst = target.resolve(source.relativize(dir));
                Files.createDirectories(dst);
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs)
                    throws IOException {
                Path dst = target.resolve(source.relativize(file));
                Files.createDirectories(dst.getParent());
                Files.copy(file, dst, StandardCopyOption.REPLACE_EXISTING);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteRecursive(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        if (Files.isRegularFile(path)) {
            Files.delete(path);
            return;
        }
        Files.walkFileTree(path, new java.nio.file.SimpleFileVisitor<>() {
            @Override
            public java.nio.file.FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs)
                    throws IOException {
                Files.delete(file);
                return java.nio.file.FileVisitResult.CONTINUE;
            }

            @Override
            public java.nio.file.FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.delete(dir);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
    }

    private Path dgspaceSystemRoot() {
        return dgspaceRepoRoot.resolve(props.getSystem().getLocal());
    }

    private Path dgspaceDoppelUserRoot(String userCode) {
        return dgspaceRepoRoot.resolve(props.getUser().getLocal()).resolve(userCode);
    }
}
