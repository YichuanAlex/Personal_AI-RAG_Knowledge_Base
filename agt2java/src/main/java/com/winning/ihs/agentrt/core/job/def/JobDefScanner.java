package com.winning.ihs.agentrt.core.job.def;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.bundle.BundleChecksum;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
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

    /** 扫描数字空间 system / doppel 下的 jobs。 */
    public int scanAll() {
        return scanDgSpaceRepos();
    }

    public int scanBundle(String bundleId, Path bundleRoot) {
        Path jobsRoot = bundleRoot.resolve("jobs");
        String scope = "workspace:" + bundleId;
        return scanDirectory(jobsRoot, scope);
    }

    public int scanDgSpaceRepos() {
        if (!com.winning.ihs.agentrt.core.bundle.BundleRuntime.isDgSpaceEnabled()) {
            return 0;
        }
        AgentRTProp props = AgentRTProp.INSTANCE;
        int count = scanRepoJobs(DgSpacePathResolver.systemRepo(props), "workspace:system");
        Path agentsRoot = DgSpacePathResolver.agentsRepo(props);
        if (Files.isDirectory(agentsRoot)) {
            try (Stream<Path> stream = Files.list(agentsRoot)) {
                for (Path agentDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String agentId = agentDir.getFileName().toString();
                    if (agentId.startsWith(".")) {
                        continue;
                    }
                    Path dotAgent = agentDir.resolve(DgSpacePathResolver.AGENT_CONFIG_DIR);
                    count += scanDirectory(dotAgent.resolve("jobs"), "workspace:agent-" + agentId);
                }
            } catch (IOException e) {
                log.warn("Failed to list agents for job scan: {}", e.getMessage());
            }
        }
        Path doppelRoot = DgSpacePathResolver.doppelRoot(props);
        if (Files.isDirectory(doppelRoot)) {
            try (Stream<Path> stream = Files.list(doppelRoot)) {
                for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String userId = userDir.getFileName().toString();
                    if (userId.startsWith(".")) {
                        continue;
                    }
                    count += scanRepoJobs(userDir, "workspace:user-" + userId);
                }
            } catch (IOException e) {
                log.warn("Failed to list doppel users for job scan: {}", e.getMessage());
            }
        }
        return count;
    }

    private int scanRepoJobs(Path repoRoot, String scope) {
        if (!Files.isDirectory(repoRoot)) {
            return 0;
        }
        Path sharedRoot = DgSpacePathResolver.userSharedDir(repoRoot);
        int count = 0;
        if (Files.isDirectory(sharedRoot)) {
            count += scanDirectory(sharedRoot.resolve("jobs"), scope);
        }
        count += scanDirectory(repoRoot.resolve("jobs"), scope);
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
            String checksum = BundleChecksum.calculateChecksum(file.toString());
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
