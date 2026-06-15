package com.winning.ihs.agentrt.job.config;

import com.winning.ihs.agentrt.job.alarm.JobAlarmSink;
import com.winning.ihs.agentrt.job.alarm.LoggingJobAlarmSink;
import com.winning.ihs.agentrt.job.control.JobExecutionReporter;
import com.winning.ihs.agentrt.job.control.NoOpJobExecutionReporter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@Configuration
@EnableConfigurationProperties(JobProperties.class)
@EnableTransactionManagement
public class JobConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public JobAlarmSink jobAlarmSink() {
        return new LoggingJobAlarmSink();
    }

    @Bean
    @ConditionalOnMissingBean
    public JobExecutionReporter jobExecutionReporter() {
        return new NoOpJobExecutionReporter();
    }

    /** agentcc 控制面 HTTP 对接占位（默认 NoOp，不发起外呼）。 */
    @Bean
    @ConditionalOnProperty(prefix = "agentrt.job.control-plane", name = "enabled", havingValue = "true")
    public JobExecutionReporter remoteJobExecutionReporter() {
        return new NoOpJobExecutionReporter();
    }
}
