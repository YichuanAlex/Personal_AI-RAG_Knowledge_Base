package com.winning.ihs.agentrt.core.job.alarm;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingJobAlarmSinkTest {

    @Test
    void logsFinalFail() {
        Logger logger = (Logger) LoggerFactory.getLogger(LoggingJobAlarmSink.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        LoggingJobAlarmSink sink = new LoggingJobAlarmSink();
        sink.onFinalFail(new JobAlarmEvent("builtin:global:memory.daily", "todo-1", "owner",
                "failed", 1000, 2));

        assertThat(appender.list)
                .anyMatch(e -> e.getFormattedMessage().contains("builtin:global:memory.daily"));
    }
}
