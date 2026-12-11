package com.course.server.ui;

import javax.swing.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;

/**
 * Custom logging handler capturing server logs into a bounded ring buffer
 * with level and keyword filtering for the Admin Dashboard console.
 */
public class ServerLogAppender extends Handler {
    private static final int MAX_ENTRIES = 5000;
    private final JTextArea logArea;
    private final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final List<LogEntry> entries = new ArrayList<>();

    private volatile String levelFilter = "ALL";
    private volatile String keywordFilter = "";

    public ServerLogAppender(JTextArea logArea) {
        this.logArea = logArea;
    }

    @Override
    public void publish(LogRecord record) {
        if (record == null || logArea == null) {
            return;
        }

        String time = LocalDateTime.now().format(formatter);
        String level = record.getLevel().getName();
        String message = record.getMessage() != null ? record.getMessage() : "";
        String line = String.format("[%s] [%-7s] %s\n", time, level, message);

        LogEntry entry = new LogEntry(level, line);
        synchronized (entries) {
            entries.add(entry);
            if (entries.size() > MAX_ENTRIES) {
                entries.subList(0, 1000).clear();
            }
        }

        if (matchesFilter(entry)) {
            SwingUtilities.invokeLater(() -> {
                logArea.append(line);
                if (logArea.getLineCount() > MAX_ENTRIES) {
                    try {
                        int endPos = logArea.getLineEndOffset(1000);
                        logArea.replaceRange("", 0, endPos);
                    } catch (Exception ignored) {
                    }
                }
                logArea.setCaretPosition(logArea.getDocument().getLength());
            });
        }
    }

    public void setFilter(String levelFilter, String keywordFilter) {
        this.levelFilter = levelFilter != null ? levelFilter : "ALL";
        this.keywordFilter = keywordFilter != null ? keywordFilter.trim().toLowerCase() : "";
        refreshView();
    }

    public void clearLogs() {
        synchronized (entries) {
            entries.clear();
        }
        SwingUtilities.invokeLater(() -> logArea.setText(""));
    }

    private void refreshView() {
        StringBuilder sb = new StringBuilder();
        synchronized (entries) {
            for (LogEntry entry : entries) {
                if (matchesFilter(entry)) {
                    sb.append(entry.formattedLine);
                }
            }
        }
        SwingUtilities.invokeLater(() -> {
            logArea.setText(sb.toString());
            logArea.setCaretPosition(logArea.getDocument().getLength());
        });
    }

    private boolean matchesFilter(LogEntry entry) {
        if (!"ALL".equalsIgnoreCase(levelFilter)) {
            if (!levelFilter.equalsIgnoreCase(entry.level)) {
                return false;
            }
        }
        if (!keywordFilter.isEmpty()) {
            return entry.formattedLine.toLowerCase().contains(keywordFilter);
        }
        return true;
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() throws SecurityException {
    }

    private record LogEntry(String level, String formattedLine) {
    }
}
