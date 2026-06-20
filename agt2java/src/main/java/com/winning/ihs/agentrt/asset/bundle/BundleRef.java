package com.winning.ihs.agentrt.asset.bundle;

import java.nio.file.Path;
import java.util.Objects;

/** 数字空间资源扫描根：路径 + 优先级 + 来源标识。 */
public class BundleRef {

    private final Path path;
    private final int priority;
    private final String bundleId;

    public BundleRef(Path path, int priority, String bundleId) {
        this.path = path;
        this.priority = priority;
        this.bundleId = bundleId;
    }

    public Path path() { return path; }

    public int priority() { return priority; }

    public String bundleId() { return bundleId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BundleRef that)) return false;
        return priority == that.priority
                && Objects.equals(path, that.path)
                && Objects.equals(bundleId, that.bundleId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(path, priority, bundleId);
    }

    @Override
    public String toString() {
        return "BundleRef{path=" + path + ", priority=" + priority + ", bundleId='" + bundleId + "'}";
    }
}
