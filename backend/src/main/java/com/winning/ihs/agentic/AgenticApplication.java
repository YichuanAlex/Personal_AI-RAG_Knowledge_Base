package com.winning.ihs.agentic;

import com.winning.ihs.agentrt.auto.configure.EnableAgentRT;
import org.mybatis.spring.boot.autoconfigure.MybatisAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiAudioSpeechAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiAudioTranscriptionAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiImageAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiModerationAutoConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Agentic 管理控制台启动类 — 嵌入式集成 agt2java runtime。
 * 排除 MybatisAutoConfiguration 以避免与 agentrt 独立 DataSource 冲突，
 * 在 SQLiteConfig 中为 agentic 管理数据手动配置 MyBatis。
 * 排除 Spring AI OpenAI 全部 auto-configuration — agentrt 通过自己的
 * ChatModelFactory + agentrt.provider.* 管理 LLM 模型，不需要 Spring AI auto-config。
 */
@SpringBootApplication(exclude = {
        MybatisAutoConfiguration.class,
        OpenAiChatAutoConfiguration.class,
        OpenAiEmbeddingAutoConfiguration.class,
        OpenAiImageAutoConfiguration.class,
        OpenAiModerationAutoConfiguration.class,
        OpenAiAudioSpeechAutoConfiguration.class,
        OpenAiAudioTranscriptionAutoConfiguration.class
})
@EnableAgentRT
public class AgenticApplication {
    public static void main(String[] args) {
        SpringApplication.run(AgenticApplication.class, args);
    }
}
