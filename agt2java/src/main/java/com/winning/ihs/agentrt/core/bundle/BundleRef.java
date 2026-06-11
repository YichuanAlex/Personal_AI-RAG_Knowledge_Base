package com.winning.ihs.agentrt.core.bundle;

import java.nio.file.Path;

/** 数字空间资源扫描根：路径 + 优先级 + 来源标识。 */
public record BundleRef(Path path, int priority, String bundleId) {}
