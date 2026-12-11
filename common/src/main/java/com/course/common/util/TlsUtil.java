package com.course.common.util;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocketFactory;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.logging.Logger;

/**
 * TLS/SSL socket factory helper for optional encrypted TCP communication.
 */
public final class TlsUtil {
    private static final Logger LOGGER = Logger.getLogger(TlsUtil.class.getName());

    private TlsUtil() {
    }

    public static SSLServerSocketFactory createServerSocketFactory(String keystorePath, String keystorePassword) throws Exception {
        if (keystorePath == null || keystorePath.isBlank()) {
            throw new IllegalArgumentException("Keystore path is required when TLS is enabled.");
        }
        char[] passwordChars = keystorePassword != null ? keystorePassword.toCharArray() : new char[0];
        KeyStore keyStore = loadKeyStore(keystorePath, passwordChars);

        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(keyStore, passwordChars);

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(kmf.getKeyManagers(), null, new SecureRandom());
        return sslContext.getServerSocketFactory();
    }

    public static SSLSocketFactory createClientSocketFactory(String truststorePath, String truststorePassword, boolean trustAllDev) throws Exception {
        if (truststorePath != null && !truststorePath.isBlank()) {
            char[] passwordChars = truststorePassword != null ? truststorePassword.toCharArray() : new char[0];
            KeyStore trustStore = loadKeyStore(truststorePath, passwordChars);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);

            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, tmf.getTrustManagers(), new SecureRandom());
            return sslContext.getSocketFactory();
        }

        if (trustAllDev) {
            LOGGER.warning("TLS enabled without truststore: using dev TrustAll TrustManager (for local/LAN testing only).");
            TrustManager[] trustAll = new TrustManager[]{
                    new X509TrustManager() {
                        @Override
                        public X509Certificate[] getAcceptedIssuers() {
                            return new X509Certificate[0];
                        }

                        @Override
                        public void checkClientTrusted(X509Certificate[] certs, String authType) {
                        }

                        @Override
                        public void checkServerTrusted(X509Certificate[] certs, String authType) {
                        }
                    }
            };
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustAll, new SecureRandom());
            return sslContext.getSocketFactory();
        }

        return (SSLSocketFactory) SSLSocketFactory.getDefault();
    }

    private static KeyStore loadKeyStore(String path, char[] passwordChars) throws Exception {
        String type = path.toLowerCase().endsWith(".p12") || path.toLowerCase().endsWith(".pfx") ? "PKCS12" : "JKS";
        KeyStore ks = KeyStore.getInstance(type);
        try (InputStream is = openResourceOrFile(path)) {
            ks.load(is, passwordChars);
        }
        return ks;
    }

    private static InputStream openResourceOrFile(String path) throws Exception {
        if (path.startsWith("classpath:")) {
            String resource = path.substring("classpath:".length());
            InputStream in = TlsUtil.class.getClassLoader().getResourceAsStream(resource);
            if (in == null) {
                throw new IllegalArgumentException("Classpath keystore not found: " + resource);
            }
            return in;
        }
        return new FileInputStream(path);
    }
}
