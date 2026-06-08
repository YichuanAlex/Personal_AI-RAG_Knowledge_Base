package com.winning.ihs.agentrt.job.definition;

import java.util.Objects;

/**
    * 任务唯一键：{source}:{scope}:{name}
 */
public final class JobKey {
    private final String source;
    private final String scope;
    private final String name;

    private JobKey(String source, String scope, String name) {
        this.source = Objects.requireNonNull(source, "source");
        this.scope = Objects.requireNonNull(scope, "scope");
        this.name = Objects.requireNonNull(name, "name");
    }

    public static JobKey of(String source, String scope, String name) {
        return new JobKey(source, scope, name);
    }

    public static JobKey parse(String jobKey) {
        int first = jobKey.indexOf(':');
        int second = jobKey.indexOf(':', first + 1);
        if (first < 0 || second < 0) {
            throw new IllegalArgumentException("invalid job_key: " + jobKey);
        }
        return new JobKey(
                jobKey.substring(0, first),
                jobKey.substring(first + 1, second),
                jobKey.substring(second + 1));
    }

    public String canonical() {
        return source + ":" + scope + ":" + name;
    }

    public String getSource() { return source; }
    public String getScope() { return scope; }
    public String getName() { return name; }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) return false;
        JobKey jobKey = (JobKey) o;
        return canonical().equals(jobKey.canonical());
    }

    @Override
    public int hashCode() {
        return canonical().hashCode();
    }
}
