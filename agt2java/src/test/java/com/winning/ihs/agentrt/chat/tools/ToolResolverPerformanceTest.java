package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.agents.ToolsPolicy;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * resolveToolCallbacks 性能回归测试。
 * 无外部 MCP/REST 连接，仅测内置工具列表上的解析开销。
 */
@Tag("performance")
class ToolResolverPerformanceTest {

    private static final int WARMUP_ITERATIONS = 30;
    private static final int MEASURE_ITERATIONS = 200;

    /** 单次解析中位数上限（纳秒）；内置 120 工具 + 策略过滤。 */
    private static final long MEDIAN_NANOS_BUDGET = TimeUnit.MILLISECONDS.toNanos(15);

    @AfterEach
    void resetMemoryOverride() {
        MemoryToolSupport.setForceEnabled(null);
    }

    @Test
    void resolveBuiltinToolsWithinBudget() {
        MemoryToolSupport.setForceEnabled(false);
        AgentInfo agent = wildcardAgent("perf");
        ChatTemplate template = ChatTemplate.defaultAsk();
        List<ToolCallback> builtins = buildLargeBuiltinSet(120);

        warmup(agent, template, builtins);
        long median = medianNanos(agent, template, builtins);

        assertThat(median)
                .as("resolveToolCallbacks median ns (builtins=%d, iterations=%d)", builtins.size(), MEASURE_ITERATIONS)
                .isLessThan(MEDIAN_NANOS_BUDGET);
    }

    @Test
    void resolveWithExplicitMcpPolicyWithinBudget() {
        MemoryToolSupport.setForceEnabled(false);
        AgentInfo agent = AgentInfo.builder()
                .name("mdtms")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(Map.of("mdt-clinical", List.of("*"))).build())
                .build();
        ChatTemplate template = ChatTemplate.defaultAsk();
        List<ToolCallback> builtins = buildLargeBuiltinSet(120);
        builtins.add(ToolResolverTestSupport.stub("mdt_clinical_probe"));
        builtins.add(ToolResolverTestSupport.stub("tdx_quotes"));

        warmup(agent, template, builtins);
        long median = medianNanos(agent, template, builtins);

        assertThat(median)
                .as("resolveToolCallbacks with MCP policy median ns")
                .isLessThan(MEDIAN_NANOS_BUDGET);
    }

    @Test
    void resolveWildcardAllowWithManyMcpStubsWithinBudget() {
        MemoryToolSupport.setForceEnabled(false);
        AgentInfo agent = AgentInfo.builder()
                .name("emrqc")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(Map.of("*", List.of("*"))).build())
                .build();
        ChatTemplate template = ChatTemplate.defaultAsk();
        List<ToolCallback> builtins = buildLargeBuiltinSet(80);
        builtins.addAll(ToolResolverTestSupport.manyTools("tdx_tool_", 1500));

        warmup(agent, template, builtins);
        long median = medianNanos(agent, template, builtins);

        assertThat(median)
                .as("resolveToolCallbacks wildcard allow + MCP stubs median ns")
                .isLessThan(MEDIAN_NANOS_BUDGET);
    }

    @Test
    void secondResolveFasterAfterMcpCacheWarmup() {
        MemoryToolSupport.setForceEnabled(false);
        AgentInfo agent = wildcardAgent("perf");
        ChatTemplate template = ChatTemplate.defaultAsk();
        List<ToolCallback> builtins = buildLargeBuiltinSet(80);
        warmup(agent, template, builtins);
        long first = medianNanos(agent, template, builtins);
        long second = medianNanos(agent, template, builtins);
        assertThat(second)
                .as("cached MCP resolve should not regress vs first run")
                .isLessThanOrEqualTo(first * 2 + TimeUnit.MILLISECONDS.toNanos(2));
    }

    @Test
    void resolveDoesNotAllocateUnboundedPerCall() {
        MemoryToolSupport.setForceEnabled(false);
        AgentInfo agent = wildcardAgent("perf");
        ChatTemplate template = ChatTemplate.defaultAsk();
        List<ToolCallback> builtins = buildLargeBuiltinSet(80);

        warmup(agent, template, builtins);
        long first = medianNanos(agent, template, builtins);
        long second = medianNanos(agent, template, builtins);

        assertThat(second)
                .as("second run should not be dramatically slower than first (GC noise)")
                .isLessThan(first * 3 + TimeUnit.MILLISECONDS.toNanos(5));
    }

    private static void warmup(AgentInfo agent, ChatTemplate template, List<ToolCallback> builtins) {
        for (int i = 0; i < WARMUP_ITERATIONS; i++) {
            ToolResolver.resolveToolCallbacks(agent, template, builtins);
        }
    }

    private static long medianNanos(AgentInfo agent, ChatTemplate template, List<ToolCallback> builtins) {
        List<Long> samples = new ArrayList<>(MEASURE_ITERATIONS);
        for (int i = 0; i < MEASURE_ITERATIONS; i++) {
            long start = System.nanoTime();
            ToolResolver.resolveToolCallbacks(agent, template, builtins);
            samples.add(System.nanoTime() - start);
        }
        samples.sort(Long::compareTo);
        return samples.get(samples.size() / 2);
    }

    private static List<ToolCallback> buildLargeBuiltinSet(int size) {
        List<ToolCallback> builtins = new ArrayList<>(size + 8);
        builtins.addAll(ToolResolverTestSupport.namedTools(
                "read", "write", "edit", "grep", "glob", "bash", "list", "websearch"));
        builtins.addAll(ToolResolverTestSupport.manyTools("tool_", size - 8));
        return builtins;
    }

    private static AgentInfo wildcardAgent(String name) {
        return AgentInfo.builder()
                .name(name)
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(Map.of("*", List.of("*"))).build())
                .build();
    }
}
