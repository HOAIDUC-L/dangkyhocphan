package com.course.client.config;

import com.course.common.constants.AppConstants;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Loads client configuration from application.properties.
 * Strictly contains NO database credentials or JDBC configs.
 */
public class ClientConfig {
    private static final Logger LOGGER = Logger.getLogger(ClientConfig.class.getName());
    private static final ClientConfig INSTANCE = new ClientConfig();

    private String serverHost;
    private int serverPort;
    private long pingIntervalMs;
    private long requestTimeoutMs;
    private String clientVersion;

    // Optional TLS settings
    private boolean tlsEnabled;
    private String tlsTruststorePath;
    private String tlsTruststorePassword;
    private boolean tlsTrustAllDev;

    // Runtime cluster / failover & RMI preferences
    private boolean autoFailoverMode = false;
    private int lastNodeIndex = 0;
    private int rmiPort = AppConstants.DEFAULT_RMI_PORT_NODE1;

    private ClientConfig() {
        loadProperties();
    }

    public static ClientConfig getInstance() {
        return INSTANCE;
    }

    private void loadProperties() {
        Properties props = new Properties();
        try (InputStream in = getClass().getClassLoader().getResourceAsStream("application.properties")) {
            if (in != null) {
                props.load(in);
            } else {
                LOGGER.warning("application.properties not found in client classpath, using defaults.");
            }
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to load client application.properties", e);
        }

        this.serverHost = props.getProperty("server.host", AppConstants.DEFAULT_HOST);
        this.serverPort = Integer.parseInt(props.getProperty("server.port", String.valueOf(AppConstants.DEFAULT_PORT)));
        this.pingIntervalMs = Long.parseLong(props.getProperty("client.ping.interval-ms", "10000"));
        this.requestTimeoutMs = Long.parseLong(props.getProperty("client.request.timeout-ms", "10000"));
        this.clientVersion = props.getProperty("client.version", "1.0.0");

        this.tlsEnabled = Boolean.parseBoolean(props.getProperty("client.tls.enabled", "false"));
        this.tlsTruststorePath = props.getProperty("client.tls.truststore-path", "").trim();
        this.tlsTruststorePassword = props.getProperty("client.tls.truststore-password", "").trim();
        this.tlsTrustAllDev = Boolean.parseBoolean(props.getProperty("client.tls.trust-all-dev", "true"));
        this.rmiPort = Integer.parseInt(props.getProperty("rmi.port", String.valueOf(AppConstants.DEFAULT_RMI_PORT_NODE1)));
    }

    public String getClientVersion() {
        return clientVersion != null ? clientVersion : "1.0.0";
    }

    public String getServerHost() {
        return serverHost;
    }

    public void setServerHost(String serverHost) {
        this.serverHost = serverHost;
    }

    public int getServerPort() {
        return serverPort;
    }

    public void setServerPort(int serverPort) {
        this.serverPort = serverPort;
    }

    public long getPingIntervalMs() {
        return pingIntervalMs;
    }

    public long getRequestTimeoutMs() {
        return requestTimeoutMs;
    }

    public boolean isTlsEnabled() {
        return tlsEnabled;
    }

    public void setTlsEnabled(boolean tlsEnabled) {
        this.tlsEnabled = tlsEnabled;
    }

    public String getTlsTruststorePath() {
        return tlsTruststorePath;
    }

    public String getTlsTruststorePassword() {
        return tlsTruststorePassword;
    }

    public boolean isTlsTrustAllDev() {
        return tlsTrustAllDev;
    }

    public boolean isAutoFailoverMode() {
        return autoFailoverMode;
    }

    public void setAutoFailoverMode(boolean autoFailoverMode) {
        this.autoFailoverMode = autoFailoverMode;
    }

    public int getLastNodeIndex() {
        return lastNodeIndex;
    }

    public void setLastNodeIndex(int lastNodeIndex) {
        this.lastNodeIndex = lastNodeIndex;
    }

    public int getRmiPort() {
        return rmiPort;
    }

    public void setRmiPort(int rmiPort) {
        this.rmiPort = rmiPort;
    }
}
