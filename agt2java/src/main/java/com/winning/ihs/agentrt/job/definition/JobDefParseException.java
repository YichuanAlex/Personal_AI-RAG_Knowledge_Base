package com.winning.ihs.agentrt.job.definition;

public class JobDefParseException extends RuntimeException {
    public JobDefParseException(String message) {
        super(message);
    }

    public JobDefParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
