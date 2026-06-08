package com.winning.ihs.agentrt.base.logger;

import ch.qos.logback.core.PropertyDefinerBase;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;

/**
    * logback 日志目录 — 从 rootDir 派生，避免相对 {@code .run/logs} 落在 user.dir
 */
public class LogDirPropertyDefiner extends PropertyDefinerBase {

    @Override
    public String getPropertyValue() {
        try {
            return RunDirResolver.resolveLogDir(AgentRTProp.INSTANCE).toString();
        } catch (Exception e) {
            addError("Failed to resolve log dir from rootDir", e);
            return RunDirResolver.DEFAULT_ROOT_DIR + "/logs";
        }
    }
}
