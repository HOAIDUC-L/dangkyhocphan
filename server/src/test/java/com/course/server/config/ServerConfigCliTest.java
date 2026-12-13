package com.course.server.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ServerConfigCliTest {

    @Test
    @DisplayName("ServerConfig parses --db-host, --db-url, and --rmi-host=auto")
    void testDbAndAutoRmiHostCliArgs() {
        ServerConfig cfg = ServerConfig.getInstance();
        String origDbUrl = cfg.getDbUrl();
        String origRmiHost = cfg.getRmiHostname();
        int origPort = cfg.getServerPort();
        String origNode = cfg.getNodeName();

        try {
            cfg.applyCliArgs(new String[]{
                    "--port=9992",
                    "--node=SERVER_NODE_2",
                    "--db-host=10.41.172.209",
                    "--rmi-host=auto",
                    "--peers=10.41.172.209:1099"
            });

            assertEquals(9992, cfg.getServerPort());
            assertEquals(1100, cfg.getRmiPort());
            assertEquals("SERVER_NODE_2", cfg.getNodeName());
            assertEquals("jdbc:postgresql://10.41.172.209:5432/course_registration", cfg.getDbUrl());
            assertNotNull(cfg.getRmiHostname());
            assertFalse(cfg.getRmiHostname().isBlank());
            assertEquals(1, cfg.getClusterPeers().size());
            assertEquals("10.41.172.209:1099", cfg.getClusterPeers().get(0));
        } finally {
            cfg.applyCliArgs(new String[]{
                    "--port=" + origPort,
                    "--node=" + origNode,
                    "--db-url=" + origDbUrl,
                    "--rmi-host=" + (origRmiHost != null ? origRmiHost : "")
            });
        }
    }
}
