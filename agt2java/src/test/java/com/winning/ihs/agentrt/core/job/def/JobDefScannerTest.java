package com.winning.ihs.agentrt.core.job.def;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobDefScannerTest {

    @Mock JobDefMapper mapper;
    @TempDir Path tempDir;

    private JobDefRepository repository;
    private JobDefScanner scanner;
    private final List<JobDef> stored = new ArrayList<>();

    @BeforeEach
    void setUp() {
        stored.clear();
        repository = new JobDefRepository(mapper);
        JobHandlerRegistry registry = new JobHandlerRegistry(List.of(handler("memory.daily")));
        scanner = new JobDefScanner(new JobDefYamlParser(), repository, registry);

        when(mapper.getByKey(any())).thenAnswer(inv -> stored.stream()
                .filter(d -> d.getJobKey().equals(inv.getArgument(0)))
                .findFirst()
                .orElse(null));
        doAnswer(inv -> {
            JobDef def = inv.getArgument(0);
            stored.removeIf(d -> d.getJobKey().equals(def.getJobKey()));
            stored.add(copy(def));
            return null;
        }).when(mapper).upsert(any());
    }

    @Test
    void upsertOnChecksumChange() throws Exception {
        Path jobs = tempDir.resolve("jobs");
        Files.createDirectories(jobs);
        Path file = jobs.resolve("demo.job.yaml");
        writeJob(file, "demo", "memory.daily");

        scanner.scanDirectory(jobs, "workspace:ws1");
        scanner.scanDirectory(jobs, "workspace:ws1");
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getVersion()).isEqualTo(1);

        Files.writeString(file, Files.readString(file).replace("memory.daily", "memory.daily"));
        Files.writeString(file, """
                metadata:
                  name: demo
                spec:
                  handler: memory.daily
                  description: changed
                  trigger:
                    type: cron
                    expression: "0 0 9 * * ?"
                """);

        scanner.scanDirectory(jobs, "workspace:ws1");
        assertThat(stored.get(0).getVersion()).isEqualTo(2);
    }

    @Test
    void skipsUnchangedChecksum() throws Exception {
        Path jobs = tempDir.resolve("jobs");
        Files.createDirectories(jobs);
        Path file = jobs.resolve("stable.job.yaml");
        writeJob(file, "stable", "memory.daily");

        scanner.scanDirectory(jobs, "workspace:ws1");
        scanner.scanDirectory(jobs, "workspace:ws1");

        verify(mapper, times(1)).upsert(any());
    }

    private static void writeJob(Path file, String name, String handler) throws Exception {
        Files.writeString(file, """
                metadata:
                  name: %s
                spec:
                  handler: %s
                  trigger:
                    type: cron
                    expression: "0 0 8 * * ?"
                """.formatted(name, handler));
    }

    private static JobHandler handler(String name) {
        return new JobHandler() {
            @Override
            public String handlerName() {
                return name;
            }

            @Override
            public JobResult execute(ExecutionContext ctx) {
                return JobResult.success("ok");
            }
        };
    }

    private static JobDef copy(JobDef src) {
        JobDef d = new JobDef();
        d.setJobKey(src.getJobKey());
        d.setVersion(src.getVersion());
        d.setChecksum(src.getChecksum());
        d.setCreatedAt(src.getCreatedAt());
        d.setUpdatedAt(src.getUpdatedAt());
        return d;
    }
}
