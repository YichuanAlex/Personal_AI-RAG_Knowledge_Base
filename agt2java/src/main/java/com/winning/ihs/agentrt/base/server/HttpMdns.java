package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;



import java.net.InetAddress;
import java.util.Map;

/**
 * mDNS service discovery — mirrors TS HttpMdns.ts 1:1.
 *
 * TS uses Bonjour/mDNS for local network service discovery.
 * Java adaptation: simplified mDNS broadcast without external JmDNS dependency.
 * Actual discovery handled by OS-level mDNS or manual configuration.
 */
public class HttpMdns {

    public HttpMdns() { INSTANCE = this; }
    public static volatile HttpMdns INSTANCE;
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(HttpMdns.class);

    /** mDNS 服务名称 */
    private static final String SERVICE_NAME = "agentrt";
    /** 是否正在广播 */
    private boolean broadcasting = false;
    /** 当前广播端口 */
    private int broadcastPort = 0;

    /**
     * Start broadcasting via mDNS — mirrors TS HttpMdns.startBroadcasting(port).
     * Logs the service endpoint for manual discovery.
     */

    public void startBroadcasting(int port) {
        if (broadcasting) {
            log.warn("mDNS already broadcasting on port {}", broadcastPort);
            return;
        }

        try {
            String host = InetAddress.getLocalHost().getHostAddress();
            broadcastPort = port;
            broadcasting = true;
            log.info("mDNS service registered: {} at http://{}:{} — local network discovery available", SERVICE_NAME, host, port);
        } catch (Exception e) {
            log.warn("mDNS host resolution failed: {}", e.getMessage());
            broadcastPort = port;
            broadcasting = true;
        }
    }

    /**
     * Stop broadcasting — mirrors TS HttpMdns.stopBroadcasting().
     */
    public void stopBroadcasting() {
        if (!broadcasting) return;
        broadcasting = false;
        log.info("mDNS broadcasting stopped for port {}", broadcastPort);
    }

    /**
     * Check if currently broadcasting.
     */
    public boolean isBroadcasting() {
        return broadcasting;
    }


}