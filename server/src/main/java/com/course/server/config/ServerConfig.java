package com.course.server.config;

import com.course.common.constants.AppConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Server configuration loader from application.properties, system properties, and CLI arguments.
 */
public class ServerConfig {
    private static final Logger LOGGER = Logger.getLogger(ServerConfig.class.getName());
    private static final ServerConfig INSTANCE = new ServerConfig();

    private String dbUrl;
    private String dbUsername;
    private String dbPassword;
    private int dbPoolMaxSize;
    private int dbPoolMinIdle;
    private long dbPoolIdleTimeout;
    private long dbPoolConnectionTimeout;

    private int serverPort;
    private int serverMaxClients;
    private long heartbeatTimeoutMs;
    private String nodeName = "SERVER_NODE_1";

    // Java RMI & Cluster Peer Configuration
    private boolean rmiEnabled = true;
    private int rmiPort = -1;
    private String rmiHostname = "";
    private String clusterPeersRaw = "";
    private boolean rmiPortExplicitlyConfigured = false;
    private boolean peersExplicitlyConfigured = false;

    // TLS / SSL Configuration
    private boolean tlsEnabled = false;
    private String tlsKeystorePath = "";
    private String tlsKeystorePassword = "";

    // Per-connection Rate Limiting
    private int rateLimitMaxRequests = 60;
    private long rateLimitWindowMs = 10000L;

    private ServerConfig() {
        loadProperties();
    }

    public static ServerConfig getInstance() {
        return INSTANCE;
    }

    private void loadProperties() {
        Properties props = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) {
                props.load(in);
            } else {
                LOGGER.warning("application.properties not found in classpath, using fallback defaults.");
            }
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to load application.properties", e);
        }

        // Optional external override file next to JAR (server.properties or application.properties)
        for (String extName : new String[]{"application.properties", "server.properties"}) {
            File extFile = new File(extName);
            if (extFile.isFile()) {
                try (InputStream extIn = new FileInputStream(extFile)) {
                    props.load(extIn);
                    LOGGER.info("Loaded external configuration override: " + extFile.getAbsolutePath());
                } catch (IOException e) {
                    LOGGER.log(Level.WARNING, "Failed to read external config: " + extName, e);
                }
            }
        }

        String sysDbHost = System.getProperty("db.host");
        String sysDbUrl = System.getProperty("db.url");
        if (sysDbUrl != null && !sysDbUrl.isBlank()) {
            this.dbUrl = sysDbUrl.trim();
        } else if (sysDbHost != null && !sysDbHost.isBlank()) {
            this.dbUrl = buildPostgresUrl(sysDbHost.trim());
        } else {
            this.dbUrl = props.getProperty("db.url", "jdbc:postgresql://localhost:5432/course_registration");
        }
        this.dbUsername = System.getProperty("db.username", props.getProperty("db.username", "postgres"));
        this.dbPassword = System.getProperty("db.password", props.getProperty("db.password", "123456"));
        this.dbPoolMaxSize = Integer.parseInt(props.getProperty("db.pool.maximum-size", "20"));
        this.dbPoolMinIdle = Integer.parseInt(props.getProperty("db.pool.minimum-idle", "5"));
        this.dbPoolIdleTimeout = Long.parseLong(props.getProperty("db.pool.idle-timeout", "30000"));
        this.dbPoolConnectionTimeout = Long.parseLong(props.getProperty("db.pool.connection-timeout", "10000"));

        String sysPort = System.getProperty("server.port");
        this.serverPort = sysPort != null ? Integer.parseInt(sysPort)
                : Integer.parseInt(props.getProperty("server.port", String.valueOf(AppConstants.DEFAULT_PORT)));

        String sysNode = System.getProperty("server.node");
        this.nodeName = sysNode != null ? sysNode : props.getProperty("server.node-name", "SERVER_NODE_1");

        this.serverMaxClients = Integer.parseInt(props.getProperty("server.max-clients", "100"));
        this.heartbeatTimeoutMs = Long.parseLong(props.getProperty("server.heartbeat.timeout-ms", "30000"));

        this.rmiEnabled = Boolean.parseBoolean(System.getProperty("rmi.enabled", props.getProperty("rmi.enabled", "true")));

        String sysRmiPort = System.getProperty("rmi.port");
        String propRmiPort = props.getProperty("rmi.port");
        if (sysRmiPort != null && !sysRmiPort.isBlank()) {
            this.rmiPort = Integer.parseInt(sysRmiPort.trim());
            this.rmiPortExplicitlyConfigured = true;
        } else if (propRmiPort != null && !propRmiPort.isBlank()) {
            this.rmiPort = Integer.parseInt(propRmiPort.trim());
            this.rmiPortExplicitlyConfigured = true;
        } else {
            this.rmiPort = deriveDefaultRmiPort(this.serverPort);
            this.rmiPortExplicitlyConfigured = false;
        }

        this.rmiHostname = System.getProperty("rmi.hostname", props.getProperty("rmi.hostname", "")).trim();

        String sysPeers = System.getProperty("cluster.peers");
        String propPeers = props.getProperty("cluster.peers");
        if (sysPeers != null) {
            this.clusterPeersRaw = sysPeers.trim();
            this.peersExplicitlyConfigured = !this.clusterPeersRaw.isEmpty();
        } else if (propPeers != null && !propPeers.isBlank()) {
            this.clusterPeersRaw = propPeers.trim();
            this.peersExplicitlyConfigured = true;
        } else {
            this.clusterPeersRaw = deriveDefaultPeers(this.serverPort);
            this.peersExplicitlyConfigured = false;
        }

        this.tlsEnabled = Boolean.parseBoolean(System.getProperty("server.tls.enabled", props.getProperty("server.tls.enabled", "false")));
        this.tlsKeystorePath = props.getProperty("server.tls.keystore-path", "").trim();
        this.tlsKeystorePassword = props.getProperty("server.tls.keystore-password", "").trim();

        this.rateLimitMaxRequests = Integer.parseInt(props.getProperty("server.rate-limit.max-requests", "60"));
        this.rateLimitWindowMs = Long.parseLong(props.getProperty("server.rate-limit.window-ms", "10000"));
    }

    /**
     * Applies dynamic arguments from CLI:
     * Supports:
     * - Positional: [port] [nodeName] (e.g. "9991" "SERVER_NODE_1")
     * - Named flags: --port=9991 --node=SERVER_NODE_1 --rmi=true --rmi-port=1099
     *   --rmi-host=192.168.1.15 --peers=127.0.0.1:1100 --tls=true
     */
    public void applyCliArgs(String[] args) {
        if (args == null || args.length == 0) {
            return;
        }

        int positionalIndex = 0;
        for (String arg : args) {
            if (arg == null || arg.isBlank() || arg.startsWith("--cli") || arg.startsWith("--headless")) {
                continue;
            }

            if (arg.startsWith("--port=")) {
                try {
                    setServerPort(Integer.parseInt(arg.substring("--port=".length()).trim()));
                } catch (NumberFormatException e) {
                    LOGGER.warning("Invalid CLI port argument: " + arg);
                }
            } else if (arg.startsWith("--node=")) {
                this.nodeName = arg.substring("--node=".length()).trim();
            } else if (arg.startsWith("--node-name=")) {
                this.nodeName = arg.substring("--node-name=".length()).trim();
            } else if (arg.startsWith("--rmi=")) {
                this.rmiEnabled = Boolean.parseBoolean(arg.substring("--rmi=".length()).trim());
            } else if (arg.startsWith("--rmi-port=")) {
                try {
                    this.rmiPort = Integer.parseInt(arg.substring("--rmi-port=".length()).trim());
                    this.rmiPortExplicitlyConfigured = true;
                } catch (NumberFormatException e) {
                    LOGGER.warning("Invalid CLI rmi-port argument: " + arg);
                }
            } else if (arg.startsWith("--rmi-host=")) {
                String rawHost = arg.substring("--rmi-host=".length()).trim();
                this.rmiHostname = "auto".equalsIgnoreCase(rawHost) ? detectLanIpv4() : rawHost;
            } else if (arg.startsWith("--db-host=")) {
                String dbHost = arg.substring("--db-host=".length()).trim();
                if (!dbHost.isEmpty()) {
                    this.dbUrl = buildPostgresUrl(dbHost);
                }
            } else if (arg.startsWith("--db-url=")) {
                String val = arg.substring("--db-url=".length()).trim();
                if (!val.isEmpty()) {
                    this.dbUrl = val;
                }
            } else if (arg.startsWith("--db-user=")) {
                this.dbUsername = arg.substring("--db-user=".length()).trim();
            } else if (arg.startsWith("--db-pass=")) {
                this.dbPassword = arg.substring("--db-pass=".length()).trim();
            } else if (arg.startsWith("--peers=")) {
                this.clusterPeersRaw = arg.substring("--peers=".length()).trim();
                this.peersExplicitlyConfigured = true;
            } else if (arg.startsWith("--peer=")) {
                this.clusterPeersRaw = arg.substring("--peer=".length()).trim();
                this.peersExplicitlyConfigured = true;
            } else if (arg.startsWith("--tls=")) {
                this.tlsEnabled = Boolean.parseBoolean(arg.substring("--tls=".length()).trim());
            } else if (!arg.startsWith("-")) {
                if (positionalIndex == 0) {
                    try {
                        setServerPort(Integer.parseInt(arg.trim()));
                    } catch (NumberFormatException e) {
                        LOGGER.warning("Invalid positional port argument: " + arg);
                    }
                    positionalIndex++;
                } else if (positionalIndex == 1) {
                    this.nodeName = arg.trim();
                    positionalIndex++;
                }
            }
        }
        LOGGER.info(String.format("Configured Node: %s | TCP Port: %d | RMI: %s (Port: %d, Host: %s) | DB: %s | TLS: %s",
                this.nodeName, this.serverPort, this.rmiEnabled ? "ON" : "OFF", getRmiPort(),
                (this.rmiHostname != null && !this.rmiHostname.isBlank()) ? this.rmiHostname : "default",
                this.dbUrl, this.tlsEnabled ? "ON" : "OFF"));
    }

    static String buildPostgresUrl(String hostOrHostPort) {
        String clean = hostOrHostPort.trim();
        if (clean.contains(":")) {
            return "jdbc:postgresql://" + clean + "/course_registration";
        }
        return "jdbc:postgresql://" + clean + ":5432/course_registration";
    }

    /**
     * Detects the machine's primary non-loopback LAN IPv4 address for RMI registration.
     */
    public static String detectLanIpv4() {
        String fallback = null;
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface iface = ifaces.nextElement();
                if (!iface.isUp() || iface.isLoopback() || iface.isVirtual()) {
                    continue;
                }
                String name = iface.getName().toLowerCase();
                boolean likelyVirtual = name.startsWith("docker") || name.startsWith("br-")
                        || name.startsWith("veth") || name.startsWith("virbr");
                Enumeration<InetAddress> addrs = iface.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress() && addr.isSiteLocalAddress()) {
                        String ip = addr.getHostAddress();
                        if (!likelyVirtual) {
                            return ip;
                        }
                        if (fallback == null) {
                            fallback = ip;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.FINE, "Could not auto-detect LAN IPv4: " + e.getMessage());
        }
        return fallback != null ? fallback : "127.0.0.1";
    }

    private static int deriveDefaultRmiPort(int tcpPort) {
        if (tcpPort == 9991) {
            return AppConstants.DEFAULT_RMI_PORT_NODE1;
        }
        if (tcpPort == 9992) {
            return AppConstants.DEFAULT_RMI_PORT_NODE2;
        }
        return tcpPort + 1000;
    }

    private static String deriveDefaultPeers(int tcpPort) {
        if (tcpPort == 9991) {
            return "127.0.0.1:" + AppConstants.DEFAULT_RMI_PORT_NODE2;
        }
        if (tcpPort == 9992) {
            return "127.0.0.1:" + AppConstants.DEFAULT_RMI_PORT_NODE1;
        }
        return "";
    }

    public List<String> getClusterPeers() {
        if (clusterPeersRaw == null || clusterPeersRaw.isBlank()) {
            return Collections.emptyList();
        }
        List<String> list = new ArrayList<>();
        for (String item : clusterPeersRaw.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) {
                list.add(trimmed);
            }
        }
        return list;
    }

    public String getDbUrl() {
        return dbUrl;
    }

    public String getDbUsername() {
        return dbUsername;
    }

    public String getDbPassword() {
        return dbPassword;
    }

    public int getDbPoolMaxSize() {
        return dbPoolMaxSize;
    }

    public int getDbPoolMinIdle() {
        return dbPoolMinIdle;
    }

    public long getDbPoolIdleTimeout() {
        return dbPoolIdleTimeout;
    }

    public long getDbPoolConnectionTimeout() {
        return dbPoolConnectionTimeout;
    }

    public int getServerPort() {
        return serverPort;
    }

    public void setServerPort(int serverPort) {
        this.serverPort = serverPort;
        if (!rmiPortExplicitlyConfigured) {
            this.rmiPort = deriveDefaultRmiPort(serverPort);
        }
        if (!peersExplicitlyConfigured) {
            this.clusterPeersRaw = deriveDefaultPeers(serverPort);
        }
    }

    public int getServerMaxClients() {
        return serverMaxClients;
    }

    public long getHeartbeatTimeoutMs() {
        return heartbeatTimeoutMs;
    }

    public String getNodeName() {
        return nodeName != null ? nodeName : "SERVER_NODE_1";
    }

    public void setNodeName(String nodeName) {
        this.nodeName = nodeName;
    }

    public boolean isRmiEnabled() {
        return rmiEnabled;
    }

    public void setRmiEnabled(boolean rmiEnabled) {
        this.rmiEnabled = rmiEnabled;
    }

    public int getRmiPort() {
        return rmiPort > 0 ? rmiPort : deriveDefaultRmiPort(serverPort);
    }

    public void setRmiPort(int rmiPort) {
        this.rmiPort = rmiPort;
        this.rmiPortExplicitlyConfigured = true;
    }

    public String getRmiHostname() {
        return rmiHostname;
    }

    public void setRmiHostname(String rmiHostname) {
        this.rmiHostname = rmiHostname;
    }

    public boolean isTlsEnabled() {
        return tlsEnabled;
    }

    public void setTlsEnabled(boolean tlsEnabled) {
        this.tlsEnabled = tlsEnabled;
    }

    public String getTlsKeystorePath() {
        return tlsKeystorePath;
    }

    public void setTlsKeystorePath(String tlsKeystorePath) {
        this.tlsKeystorePath = tlsKeystorePath;
    }

    public String getTlsKeystorePassword() {
        return tlsKeystorePassword;
    }

    public void setTlsKeystorePassword(String tlsKeystorePassword) {
        this.tlsKeystorePassword = tlsKeystorePassword;
    }

    public int getRateLimitMaxRequests() {
        return rateLimitMaxRequests;
    }

    public long getRateLimitWindowMs() {
        return rateLimitWindowMs;
    }
}
