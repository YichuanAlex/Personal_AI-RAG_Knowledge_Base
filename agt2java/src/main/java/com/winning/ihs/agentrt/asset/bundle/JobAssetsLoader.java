package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.job.definition.JobDefParseException;
import com.winning.ihs.agentrt.job.definition.JobDefYamlParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Stream;

/** 加载 bundle jobs 目录下的 .job.yaml 文件。 */
final class JobAssetsLoader {

    private static final Logger log = LoggerFactory.getLogger(JobAssetsLoader.class);
    private static final JobDefYamlParser PARSER = new JobDefYamlParser();

    private JobAssetsLoader() {}

    static List<JobDefYamlParser.ParsedJobDef> load(Path bundleRoot) {
        Path jobsRoot = bundleRoot.resolve(BundleAssetType.JOB.dirName());
        if (!Files.isDirectory(jobsRoot)) {
            return List.of();
        }
        LinkedHashMap<String, JobDefYamlParser.ParsedJobDef> byName = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.walk(jobsRoot)) {
            for (Path file : walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".job.yaml"))
                    .sorted()
                    .toList()) {
                try {
                    JobDefYamlParser.ParsedJobDef parsed = PARSER.parse(file);
                    byName.putIfAbsent(parsed.getName(), parsed);
                } catch (JobDefParseException e) {
                    log.warn("Skip invalid job {}: {}", file, e.getMessage());
                } catch (Exception e) {
                    log.warn("Failed to parse job {}: {}", file, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("Failed to scan jobs dir {}: {}", jobsRoot, e.getMessage());
        }
        return List.copyOf(byName.values());
    }
}
