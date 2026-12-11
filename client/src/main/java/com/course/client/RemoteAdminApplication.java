package com.course.client;

import com.course.client.config.ClientConfig;
import com.course.client.ui.RemoteAdminFrame;

import java.awt.EventQueue;

/**
 * Standalone entry point for the Java RMI Remote Admin Console.
 */
public class RemoteAdminApplication {
    public static void main(String[] args) {
        String host = ClientConfig.getInstance().getServerHost();
        int port = ClientConfig.getInstance().getRmiPort();
        if (args != null) {
            for (String arg : args) {
                if (arg.startsWith("--host=")) {
                    host = arg.substring("--host=".length()).trim();
                } else if (arg.startsWith("--port=")) {
                    try {
                        port = Integer.parseInt(arg.substring("--port=".length()).trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        }
        final String finalHost = host;
        final int finalPort = port;
        EventQueue.invokeLater(() -> {
            RemoteAdminFrame frame = new RemoteAdminFrame(finalHost, finalPort);
            frame.setDefaultCloseOperation(javax.swing.WindowConstants.EXIT_ON_CLOSE);
            frame.setVisible(true);
        });
    }
}
