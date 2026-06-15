package com.winning.ihs.agentrt.tools.db;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

/** 手工探测 db_connection.yaml — 默认 @Disabled */
class DbConnectionProbeManualTest {

    private static void probe(String label, String url, String user, String password) throws Exception {
        try (Connection conn = DriverManager.getConnection(url, user, password);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT 1 FROM dual")) {
            rs.next();
            System.out.println(label + " OK: " + rs.getInt(1));
        }
    }

    @Test
    @Disabled("manual connectivity check")
    void probeConfiguredUrls() throws Exception {
        String user = "WINDBA";
        String password = "Win.2024";
        String service = "winex_rc_991827";
        probe("direct", "jdbc:oracle:thin:@//172.16.9.192:1521/" + service, user, password);
        probe("tunnel", "jdbc:oracle:thin:@//127.0.0.1:8098/" + service, user, password);
    }
}
