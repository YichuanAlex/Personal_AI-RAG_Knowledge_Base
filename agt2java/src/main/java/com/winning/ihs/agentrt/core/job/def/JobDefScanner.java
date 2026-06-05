package com.winning.ihs.agentrt.core.job.def;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.bundle.BundleHotReloadUtils;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathResolver;
import com.winning.ihs.agentrt.core.job.execute.JobHandlerRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** 扫描 jobs 目录下 {@code *.job.yaml} 并幂等 upsert {@code agentrt_job_def}。 */
@Component
@ConditionalOnProperty(prefix = "job", name = "enabled", havingValue = "true")
public class JobDefScanner {

    private static final Logger log = LoggerFactory.getLogger(JobDefScanner.class);

    public static volatile JobDefScanner INSTANCE;

    private final JobDefYamlParser parser;
    private final JobDefRepository repository;
    private final JobHandlerRegistry handlerRegistry;

    public JobDefScanner(JobDefYamlParser parser, JobDefRepository repository, JobHandlerRegistry handlerRegistry) {
        this.parser = parser;
        this.repository = repository;
        this.handlerRegistry = handlerRegistry;
        INSTANCE = this;
    }

    /** 扫描 legacy bundles + 数字空间仓库。 */
    public int scanAll() {
        int count = 0;
        for (BundleConfig bundle : AgentRTProp.INSTANCE.getBundles()) {
            if (!bundle.isEnabled() || bundle.getPath() == null) {
                continue;
            }
            count += scanBundle(bundle.getId(), Path.of(bundle.getPath()));
        }
        count += scanDigitalSpaceRepos();
        return count;
    }

    public int scanBundle(String bundleId, Path bundleRoot) {
        Path jobsRoot = bundleRoot.resolve("jobs");
        String scope = "workspace:" + bundleId;
        return scanDirectory(jobsRoot, scope);
    }

    public int scanDigitalSpaceRepos() {
        if (!com.winning.ihs.agentrt.core.resource.ResourceService.isDigitalSpaceEnabled()) {
            return 0;
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        int count = 0;
        Path systemRepo = DigitalSpacePathResolver.systemRepo(props);
        count += scanRepoJobs(systemRepo, "workspace:system");
        Path usersRoot = DigitalSpacePathResolver.doppelUserRepo(props, "_placeholder").getParent();
        if (Files.isDirectory(usersRoot)) {
            try (Stream<Path> stream = Files.list(usersRoot)) {
                for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String userId = userDir.getFileName().toString();
                    if (userId.startsWith(".")) {
                        continue;
                    }
                    count += scanRepoJobs(userDir, "workspace:user-" + userId);
                }
            } catch (IOException e) {
                log.warn("Failed to list user repos for job scan: {}", e.getMessage());
            }
        }
        return count;
    }

    private int scanRepoJobs(Path repoRoot, String scope) {
        if (!Files.isDirectory(repoRoot)) {
            return 0;
        }
        Path resourceRoot = DigitalSpacePathResolver.resolveResourceRoot(repoRoot);
        int count = scanDirectory(resourceRoot.resolve("jobs"), scope);
        if (!resourceRoot.equals(repoRoot)) {
            count += scanDirectory(repoRoot.resolve("jobs"), scope);
        }
        return count;
    }

    /**
     * @return upsert 次数（checksum 未变则跳过）
     */
    public int scanDirectory(Path jobsRoot, String scope) {
        if (!Files.isDirectory(jobsRoot)) {
            return 0;
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(jobsRoot)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".job.yaml"))
                    .forEach(files::add);
        } catch (IOException e) {
            log.warn("Job scan failed for {}: {}", jobsRoot, e.getMessage());
            return 0;
        }
        int upserts = 0;
        for (Path file : files) {
            if (upsertFile(file, scope)) {
                upserts++;
            }
        }
        if (upserts > 0) {
            log.info("Job def scan {}: {} upsert(s) from {} file(s)", jobsRoot, upserts, files.size());
        }
        return upserts;
    }

    boolean upsertFile(Path file, String scope) {
        try {
            String checksum = BundleHotReloadUtils.calculateChecksum(file.toString());
            JobDefYamlParser.ParsedJobDef parsed = parser.parse(file);
            String jobKey = JobKey.of("resource", scope, parsed.getName()).canonical();
            Optional<JobDef> existing = repository.getByKey(jobKey);
            if (existing.isPresent() && checksum.equals(existing.get().getChecksum())) {
                return false;
            }
            JobDef def = parser.toJobDef(parsed, scope, checksum, handlerRegistry);
            int nextVersion = existing.map(JobDef::getVersion).orElse(0) + 1;
            def.setVersion(nextVersion);
            if (existing.isPresent()) {
                def.setCreatedAt(existing.get().getCreatedAt());
            }
            repository.upsert(def);
            return true;
        } catch (JobDefParseException e) {
            log.warn("Skip invalid job file {}: {}", file, e.getMessage());
            return false;
        } catch (Exception e) {
            log.warn("Failed to upsert job from {}: {}", file, e.getMessage());
            return false;
        }
    }
}
