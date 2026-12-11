package com.course.server.network;

import com.course.common.constants.AppConstants;
import com.course.common.protocol.Action;
import com.course.common.protocol.ErrorCode;
import com.course.common.protocol.Request;
import com.course.common.protocol.Response;
import com.course.common.util.JsonUtil;
import com.course.server.config.ServerConfig;
import com.course.server.session.ClientSession;
import com.course.server.session.SessionManager;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Handles communication with a single connected client over TCP Socket.
 * Enforces bounded frame size and per-connection sliding-window rate limiting.
 */
public class ClientHandler implements Runnable {
    private static final Logger LOGGER = Logger.getLogger(ClientHandler.class.getName());

    private final Socket socket;
    private final String sessionId;
    private final int maxFrameBytes;
    private final int rateLimitMaxRequests;
    private final long rateLimitWindowMs;
    private final Deque<Long> requestTimestamps = new ArrayDeque<>();

    private ClientSession session;
    private BufferedReader reader;
    private PrintWriter writer;
    private volatile boolean running = true;

    public ClientHandler(Socket socket) {
        this(socket,
                AppConstants.MAX_FRAME_BYTES,
                ServerConfig.getInstance().getRateLimitMaxRequests(),
                ServerConfig.getInstance().getRateLimitWindowMs());
    }

    public ClientHandler(Socket socket, int maxFrameBytes, int rateLimitMaxRequests, long rateLimitWindowMs) {
        this.socket = socket;
        this.sessionId = "SESS-" + UUID.randomUUID().toString().substring(0, 8);
        this.maxFrameBytes = maxFrameBytes;
        this.rateLimitMaxRequests = rateLimitMaxRequests;
        this.rateLimitWindowMs = rateLimitWindowMs;
    }

    @Override
    public void run() {
        try {
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.writer = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

            this.session = new ClientSession(sessionId, socket, writer);
            SessionManager.getInstance().addSession(session);

            LOGGER.info(String.format("Client connected from %s:%d (Session ID: %s)",
                    session.getClientIp(), session.getClientPort(), sessionId));

            String line;
            while (running && (line = readBoundedLine(reader, maxFrameBytes)) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }

                try {
                    Request request = JsonUtil.fromJson(line, Request.class);
                    if (request == null) {
                        session.sendResponse(Response.error(Action.ERROR, null, ErrorCode.INVALID_REQUEST, "Gói tin không đúng định dạng JSON."));
                        continue;
                    }

                    // Sliding-window rate limiting (exempt heartbeat PING)
                    if (request.getAction() != Action.PING && isRateLimited()) {
                        LOGGER.warning(String.format("Rate limit exceeded on session %s (User: %s)",
                                sessionId, session.getStudentId()));
                        session.sendResponse(Response.error(
                                request.getAction() != null ? request.getAction() : Action.ERROR,
                                request.getRequestId(),
                                ErrorCode.RATE_LIMIT_EXCEEDED,
                                ErrorCode.RATE_LIMIT_EXCEEDED.getDefaultMessage()));
                        continue;
                    }

                    Response response = ProtocolHandler.getInstance().handle(session, request);
                    if (response != null) {
                        session.sendResponse(response);
                    }
                } catch (Exception e) {
                    LOGGER.log(Level.WARNING, "Error processing client message: " + line, e);
                    session.sendResponse(Response.error(Action.ERROR, null, ErrorCode.INVALID_REQUEST, "Lỗi phân tích cú pháp JSON: " + e.getMessage()));
                }
            }
        } catch (FrameTooLargeException e) {
            LOGGER.warning(String.format("Oversized frame rejected on session %s (%s). Closing socket.", sessionId, e.getMessage()));
            if (session != null) {
                session.sendResponse(Response.error(Action.ERROR, null, ErrorCode.INVALID_REQUEST,
                        "Kích thước gói tin vượt quá giới hạn cho phép (" + maxFrameBytes + " bytes)."));
            }
        } catch (SocketException e) {
            LOGGER.info(String.format("Client disconnected abruptly (Session: %s, Error: %s)", sessionId, e.getMessage()));
        } catch (IOException e) {
            LOGGER.log(Level.INFO, "I/O error on session " + sessionId, e);
        } finally {
            cleanup();
        }
    }

    /**
     * Reads one newline-terminated frame up to maxBytes characters/bytes without allocating unbounded memory.
     */
    static String readBoundedLine(BufferedReader reader, int maxBytes) throws IOException {
        StringBuilder sb = new StringBuilder();
        int ch;
        while ((ch = reader.read()) != -1) {
            if (ch == '\n') {
                return sb.toString();
            }
            if (ch == '\r') {
                continue;
            }
            sb.append((char) ch);
            if (sb.length() > maxBytes) {
                throw new FrameTooLargeException("Frame exceeded " + maxBytes + " chars");
            }
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private boolean isRateLimited() {
        if (rateLimitMaxRequests <= 0 || rateLimitWindowMs <= 0) {
            return false;
        }
        long now = System.currentTimeMillis();
        long cutoff = now - rateLimitWindowMs;
        while (!requestTimestamps.isEmpty() && requestTimestamps.peekFirst() < cutoff) {
            requestTimestamps.pollFirst();
        }
        if (requestTimestamps.size() >= rateLimitMaxRequests) {
            return true;
        }
        requestTimestamps.addLast(now);
        return false;
    }

    public void stop() {
        this.running = false;
        cleanup();
    }

    private synchronized void cleanup() {
        running = false;
        if (session != null) {
            SessionManager.getInstance().removeSession(sessionId);
        }
        try {
            if (reader != null) {
                reader.close();
            }
        } catch (IOException ignored) {
        }
        if (writer != null) {
            writer.close();
        }
        try {
            if (socket != null && !socket.isClosed()) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
        LOGGER.fine("Cleaned up resources for session " + sessionId);
    }

    public String getSessionId() {
        return sessionId;
    }

    public ClientSession getSession() {
        return session;
    }

    static class FrameTooLargeException extends IOException {
        FrameTooLargeException(String message) {
            super(message);
        }
    }
}
