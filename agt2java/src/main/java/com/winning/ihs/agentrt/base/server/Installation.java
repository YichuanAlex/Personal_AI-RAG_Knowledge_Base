package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
    * Installation status tracker
    * @Component, tracks installation/first-run state
    * Method: isInstalled() → boolean, getInstallInfo() → Map
 */
public class Installation {

    public Installation() { INSTANCE = this; }
    public static volatile Installation INSTANCE;
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(Installation.class);

    /** 应用是否已完成首次安装 */
    private volatile boolean installed = false;

    /**
        * Check if the application has been installed
     */

    public boolean isInstalled() {
        return installed;
    }

    /**
        * Mark as installed
     */
    public void markInstalled() {
        installed = true;
        log.info("Installation marked as complete");
    }

    /**
        * Get installation info
     */
    public Map<String, Object> getInstallInfo() {
        return Map.of(
                "installed", installed,
                "version", "0.1.0-SNAPSHOT",
                "timestamp", System.currentTimeMillis()
        );
    }

    /**
        * Reset installation state (for testing or re-install)
     */
    public void reset() {
        installed = false;
        log.info("Installation state reset");
    }

}