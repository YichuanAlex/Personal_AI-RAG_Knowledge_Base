package com.winning.ihs.agentrt.core.job.standalone;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.execute.JobHandler;
import com.winning.ihs.agentrt.core.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.core.job.execute.JobResult;
import com.winning.ihs.agentrt.core.job.execute.ExecutionContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class StandaloneJobRunnerTest {

    @Test
    void runsBuiltinWithoutDb() {
        AtomicInteger runs = new AtomicInteger();
        JobHandler handler = new JobHandler() {
            @Override
            public String handlerName() {
                return "noop";
            }

            @Override
            public JobResult execute(ExecutionContext ctx) {
                runs.incrementAndGet();
                return JobResult.success("ok");
            }
        };
        StandaloneJobQueue queue = new StandaloneJobQueue();
        JobDef def = new JobDef();
        def.setJobKey("builtin:global:memory.daily");
        def.setHandler("noop");
        queue.enqueue(def, System.currentTimeMillis() - 1000);

        StandaloneJobRunner runner = new StandaloneJobRunner(queue, new JobHandlerRegistry(List.of(handler)));
        int executed = runner.tick();

        assertThat(executed).isEqualTo(1);
        assertThat(runs.get()).isEqualTo(1);
        assertThat(queue.size()).isZero();
    }
}
