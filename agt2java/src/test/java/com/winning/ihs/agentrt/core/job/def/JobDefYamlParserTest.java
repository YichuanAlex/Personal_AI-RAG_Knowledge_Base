package com.winning.ihs.agentrt.core.job.def;

import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JobDefYamlParserTest {

    private JobDefYamlParser parser;
    private JobHandlerRegistry registry;

    @BeforeEach
    void setUp() {
        parser = new JobDefYamlParser();
        registry = new JobHandlerRegistry(List.of(new JobHandler() {
            @Override
            public String handlerName() {
                return "memory.daily";
            }

            @Override
            public JobResult execute(ExecutionContext ctx) {
                return JobResult.success("ok");
            }
        }));
    }

    @Test
    void parsesMinimalCronJob() throws Exception {
        Path file = Path.of(Objects.requireNonNull(
                getClass().getClassLoader().getResource("job/sample-cron.job.yaml")).toURI());
        JobDefYamlParser.ParsedJobDef parsed = parser.parse(file);
        assertThat(parsed.getName()).isEqualTo("sample-cron");
        assertThat(parsed.getHandler()).isEqualTo("memory.daily");
        assertThat(parsed.getTriggerType()).isEqualTo("cron");
        assertThat(parsed.getTriggerExpr()).isEqualTo("0 0 8 * * ?");
        assertThat(parsed.getTriggerTz()).isEqualTo("Asia/Shanghai");
    }

    @Test
    void rejectsMissingName() {
        String yaml = """
                apiVersion: agentrt.io/job/v1
                kind: JobDefinition
                metadata: {}
                spec:
                  handler: memory.daily
                """;
        assertThatThrownBy(() -> parser.parseString(yaml, Path.of("bad.job.yaml")))
                .isInstanceOf(JobDefParseException.class)
                .hasMessageContaining("metadata.name");
    }

    @Test
    void unknownHandlerMarksDisabled() {
        String yaml = """
                metadata:
                  name: unknown-handler-job
                spec:
                  handler: not.exists
                  trigger:
                    type: cron
                    expression: "0 0 1 * * ?"
                """;
        var record = parser.toRecord(parser.parseString(yaml, Path.of("x.job.yaml")),
                "workspace:test", "abc", registry);
        assertThat(record.isEnabled()).isFalse();
    }

    @Test
    void parsesMisfireAndBlock() {
        String yaml = """
                metadata:
                  name: policies
                spec:
                  handler: memory.daily
                  misfireStrategy: EXECUTE_ONCE
                  blockStrategy: COVER_EARLY
                  trigger:
                    type: fixed_delay
                    interval: 10m
                """;
        JobDefYamlParser.ParsedJobDef parsed = parser.parseString(yaml, Path.of("p.job.yaml"));
        assertThat(parsed.getMisfireStrategy()).isEqualTo(JobDefRecord.MISFIRE_EXECUTE_ONCE);
        assertThat(parsed.getBlockStrategy()).isEqualTo(JobDefRecord.BLOCK_COVER_EARLY);
        assertThat(parsed.getTriggerType()).isEqualTo("fixed_delay");
        assertThat(parsed.getTriggerExpr()).isEqualTo("fixed_delay:10m");
    }
}
