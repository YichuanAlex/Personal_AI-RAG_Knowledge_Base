package com.winning.ihs.agentrt.core.resource;

import java.nio.file.Path;

/** 数字空间资源扫描根：路径 + 优先级 + 来源标识。 */
public record ResourceRoot(Path path, int priority, String sourceId) {}
