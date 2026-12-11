package com.course.server.network;

import com.course.common.protocol.Action;
import com.course.common.protocol.ErrorCode;
import com.course.common.protocol.Request;
import com.course.common.protocol.Response;
import com.course.common.util.JsonUtil;
import com.course.server.session.SessionManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterAndFrameLimitTest {

    @Test
    @DisplayName("ClientHandler rejects oversized JSON frames exceeding maxFrameBytes")
    void testOversizedFrameRejected() throws Exception {
        SessionManager.getInstance().clearAll();
        try (ServerSocket ss = new ServerSocket(0)) {
            int port = ss.getLocalPort();
            Thread serverThread = new Thread(() -> {
                try {
                    Socket accepted = ss.accept();
                    new ClientHandler(accepted, 256, 50, 10000).run();
                } catch (IOException ignored) {
                }
            });
            serverThread.setDaemon(true);
            serverThread.start();

            try (Socket client = new Socket("127.0.0.1", port)) {
                PrintWriter writer = new PrintWriter(new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8), true);
                BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));

                String oversized = "{\"action\":\"PING\",\"data\":\"" + "A".repeat(400) + "\"}";
                writer.println(oversized);

                String respLine = reader.readLine();
                assertNotNull(respLine);
                Response resp = JsonUtil.fromJson(respLine, Response.class);
                assertFalse(resp.isSuccess());
                assertEquals(ErrorCode.INVALID_REQUEST, resp.getErrorCode());
            }
        } finally {
            SessionManager.getInstance().clearAll();
        }
    }

    @Test
    @DisplayName("ClientHandler throttles rapid bursts exceeding rateLimitMaxRequests with RATE_LIMIT_EXCEEDED")
    void testRateLimitingEnforced() throws Exception {
        SessionManager.getInstance().clearAll();
        try (ServerSocket ss = new ServerSocket(0)) {
            int port = ss.getLocalPort();
            Thread serverThread = new Thread(() -> {
                try {
                    Socket accepted = ss.accept();
                    new ClientHandler(accepted, 4096, 3, 10000).run();
                } catch (IOException ignored) {
                }
            });
            serverThread.setDaemon(true);
            serverThread.start();

            try (Socket client = new Socket("127.0.0.1", port)) {
                PrintWriter writer = new PrintWriter(new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8), true);
                BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));

                Response fourthResp = null;
                for (int i = 0; i < 4; i++) {
                    writer.println(JsonUtil.toJson(Request.of(Action.GET_COURSES, null)));
                    String line = reader.readLine();
                    assertNotNull(line);
                    Response r = JsonUtil.fromJson(line, Response.class);
                    if (i == 3) {
                        fourthResp = r;
                    }
                }
                assertNotNull(fourthResp);
                assertFalse(fourthResp.isSuccess());
                assertEquals(ErrorCode.RATE_LIMIT_EXCEEDED, fourthResp.getErrorCode());
            }
        } finally {
            SessionManager.getInstance().clearAll();
        }
    }
}
