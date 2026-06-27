package com.winning.ihs.agentrt.asset.builtin;

import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URL;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;
import java.util.Optional;

/**
 * 内置管理类技能（agent_create / avatar_create）的 BundleRef。
 *
 * <p>从 classpath {@code /skills} 解压到临时目录，作为只读 bundle 挂载给 fullAccess 智能体（BuildAgent）。
 * 这些技能只对 BuildAgent 可见，靠 SKILL.md frontmatter 的 {@code metadata.agents:[build]} 白名单过滤。
 */
public class BuiltinSkillsBundleRef {

    private static final Logger log = LoggerFactory.getLogger(BuiltinSkillsBundleRef.class);

    /** classpath 内技能根目录。对应 src/main/resources/skills。 */
    private static final String CLASSPATH_DIR = "/skills";

    /** bundle 标识。 */
    private static final String BUNDLE_ID = "builtin-skills";

    /** 优先级：高于 system/group/doppel/agent 自有技能，作为内置管理类兜底。 */
    private static final int PRIORITY = 100;

    private static volatile BundleRef cached;

    /** 返回内置管理技能 bundle；若 classpath 无 /skills 或解压失败则返回 empty。 */
    public static synchronized Optional<BundleRef> get() {
        if (cached != null) {
            return Optional.of(cached);
        }
        try {
            Path root = extractFromClasspath();
            if (root == null) {
                return Optional.empty();
            }
            cached = new BundleRef(root, PRIORITY, BUNDLE_ID);
            return Optional.of(cached);
        } catch (IOException e) {
            log.warn("extract builtin skills failed: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    /**
     * 将 classpath {@code /skills} 解压到临时目录 {@code tmp/skills/}，
     * 返回 {@code tmp} 作为 BundleRef 根（SkillAssetsLoader 会在 tmp/skills/ 下找技能）。
     */
    private static Path extractFromClasspath() throws IOException {
        URL dirUrl = BuiltinSkillsBundleRef.class.getResource(CLASSPATH_DIR);
        if (dirUrl == null) {
            log.debug("classpath {} not found, builtin management skills disabled", CLASSPATH_DIR);
            return null;
        }

        Path tmp = Files.createTempDirectory("agentrt-builtin-skills-");
        Path skillsDir = tmp.resolve("skills");
        Files.createDirectories(skillsDir);

        URI uri;
        try {
            uri = dirUrl.toURI();
        } catch (Exception e) {
            log.warn("resolve classpath {} uri failed: {}", CLASSPATH_DIR, e.getMessage());
            return null;
        }

        try {
            Path cpRoot = Paths.get(uri);
            copyTree(cpRoot, skillsDir);
        } catch (FileSystemNotFoundException fsne) {
            // 资源位于 jar 内：打开 zip 文件系统遍历
            try (FileSystem fs = FileSystems.newFileSystem(uri, Map.of())) {
                Path cpRoot = fs.getPath(CLASSPATH_DIR);
                copyTree(cpRoot, skillsDir);
            }
        }
        log.info("builtin management skills extracted to {}", tmp);
        return tmp;
    }

    private static void copyTree(Path src, Path dst) throws IOException {
        Files.walkFileTree(src, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(dst.resolve(src.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path out = dst.resolve(src.relativize(file).toString());
                Files.createDirectories(out.getParent());
                try (InputStream in = Files.newInputStream(file);
                     OutputStream os = Files.newOutputStream(out)) {
                    in.transferTo(os);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
