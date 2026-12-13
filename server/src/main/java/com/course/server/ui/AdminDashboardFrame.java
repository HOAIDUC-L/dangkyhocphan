package com.course.server.ui;

import com.course.common.dto.AnnouncementDto;
import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.OperationResultDto;
import com.course.common.model.SessionLog;
import com.course.common.protocol.Response;
import com.course.server.ServerContext;
import com.course.server.config.ServerConfig;
import com.course.server.network.PostgresNotificationListener;
import com.course.server.network.TcpServer;
import com.course.server.rmi.RmiServerManager;
import com.course.server.session.SessionManager;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.logging.Logger;

/**
 * Swing Admin Dashboard managing TCP Server, Java RMI Server, Cross-Node Cluster Sessions,
 * Course CRUD, User Accounts, Session Audit Logs, and Filterable Server Event Logs.
 */
public class AdminDashboardFrame extends JFrame {
    private static final Logger ROOT_LOGGER = Logger.getLogger("com.course.server");

    private static final Font FONT_HEADER = new Font(Font.SANS_SERIF, Font.BOLD, 17);
    private static final Font FONT_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 13);
    private static final Font FONT_REGULAR = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    private static final Font FONT_MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    private static final Color COLOR_PRIMARY = new Color(15, 43, 92);
    private static final Color COLOR_ACCENT = new Color(37, 99, 235);
    private static final Color COLOR_SUCCESS = new Color(16, 185, 129);
    private static final Color COLOR_DANGER = new Color(239, 68, 68);
    private static final Color COLOR_WARNING = new Color(217, 119, 6);

    private TcpServer tcpServer;
    private final ServerConfig config = ServerConfig.getInstance();
    private boolean darkMode = false;

    // Top controls & status badges
    private JButton btnStartServer;
    private JButton btnStopServer;
    private JTextField txtPort;
    private JLabel lblStatusBadge;
    private JLabel lblRmiBadge;
    private JLabel lblPgSyncBadge;
    private JLabel lblOnlineBadge;
    private JButton btnRegWindowToggle;
    private boolean registrationOpen = true;

    // Tab 1: Cluster Sessions
    private JTable tableClients;
    private DefaultTableModel tableModelClients;
    private JButton btnKickClient;
    private JButton btnRefreshClients;

    // Tab 2 & 3: Subpanels
    private AdminCoursesPanel coursesPanel;
    private AdminUsersPanel usersPanel;

    // Tab 4: DB Session Logs
    private DefaultTableModel sessionLogsModel;

    // Tab 5: Server Log Console
    private JTextArea txtLogArea;
    private ServerLogAppender logAppender;
    private JComboBox<String> cbLogLevel;
    private JTextField txtLogSearch;

    private final Timer autoRefreshTimer;
    private final DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final DateTimeFormatter dbTimeFormatter = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");

    public AdminDashboardFrame() {
        setupLookAndFeel();

        setTitle("Course Registration System - [" + config.getNodeName() + "] (TCP: "
                + config.getServerPort() + " | RMI: " + config.getRmiPort() + ")");
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setSize(1240, 790);
        setMinimumSize(new Dimension(1040, 660));
        setLocationRelativeTo(null);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                handleExit();
            }
        });

        ServerContext.getInstance().initialize(null);

        JPanel mainContainer = new JPanel(new BorderLayout(10, 10));
        mainContainer.setBorder(new EmptyBorder(10, 12, 10, 12));
        setContentPane(mainContainer);

        mainContainer.add(createTopControlPanel(), BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(FONT_TITLE);

        coursesPanel = new AdminCoursesPanel();
        usersPanel = new AdminUsersPanel(this::refreshOnlineClients);

        tabs.addTab("  Phiên Kết Nối (Toàn Cụm)  ", createClientsPanel());
        tabs.addTab("  Quản Lý Học Phần  ", coursesPanel);
        tabs.addTab("  Quản Lý Tài Khoản  ", usersPanel);
        tabs.addTab("  Lịch Sử Phiên (DB)  ", createSessionLogsTab());
        tabs.addTab("  Nhật Ký Máy Chủ  ", createLogPanel());

        tabs.addChangeListener(e -> {
            int idx = tabs.getSelectedIndex();
            if (idx == 1) coursesPanel.refresh();
            else if (idx == 2) usersPanel.refresh();
            else if (idx == 3) refreshDbSessionLogs();
        });

        mainContainer.add(tabs, BorderLayout.CENTER);

        logAppender = new ServerLogAppender(txtLogArea);
        ROOT_LOGGER.addHandler(logAppender);

        autoRefreshTimer = new Timer(2500, e -> refreshOnlineClients());
        autoRefreshTimer.start();

        syncRegistrationWindowState();
        startServerAction();
    }

    private void setupLookAndFeel() {
        try {
            FlatLightLaf.setup();
        } catch (Throwable t) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
        }
        UIManager.put("defaultFont", FONT_REGULAR);
    }

    private JPanel createTopControlPanel() {
        JPanel wrapper = new JPanel();
        wrapper.setLayout(new BoxLayout(wrapper, BoxLayout.Y_AXIS));
        wrapper.setBorder(new CompoundBorder(
                new LineBorder(new Color(200, 208, 220), 1),
                new EmptyBorder(8, 12, 8, 12)
        ));

        JPanel row1 = new JPanel(new BorderLayout(12, 6));
        row1.setOpaque(false);

        JLabel lblTitle = new JLabel("ADMIN DASHBOARD - " + config.getNodeName());
        lblTitle.setFont(FONT_HEADER);
        lblTitle.setForeground(COLOR_PRIMARY);
        row1.add(lblTitle, BorderLayout.WEST);

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        controls.setOpaque(false);

        controls.add(new JLabel("Port TCP:"));
        txtPort = new JTextField(String.valueOf(config.getServerPort()), 5);
        txtPort.setHorizontalAlignment(SwingConstants.CENTER);
        controls.add(txtPort);

        btnStartServer = new JButton("START");
        btnStartServer.setFont(FONT_TITLE);
        btnStartServer.setBackground(COLOR_SUCCESS);
        btnStartServer.setForeground(Color.WHITE);
        btnStartServer.addActionListener(e -> startServerAction());
        controls.add(btnStartServer);

        btnStopServer = new JButton("STOP");
        btnStopServer.setFont(FONT_TITLE);
        btnStopServer.setBackground(COLOR_DANGER);
        btnStopServer.setForeground(Color.WHITE);
        btnStopServer.setEnabled(false);
        btnStopServer.addActionListener(e -> stopServerAction());
        controls.add(btnStopServer);

        btnRegWindowToggle = new JButton("Đợt ĐK: ĐANG MỞ");
        btnRegWindowToggle.setFont(FONT_TITLE);
        btnRegWindowToggle.setBackground(COLOR_SUCCESS);
        btnRegWindowToggle.setForeground(Color.WHITE);
        btnRegWindowToggle.addActionListener(e -> toggleRegistrationWindow());
        controls.add(btnRegWindowToggle);

        JButton btnOpenBroadcast = new JButton("Phát Thông Báo");
        btnOpenBroadcast.setFont(FONT_TITLE);
        btnOpenBroadcast.setBackground(COLOR_ACCENT);
        btnOpenBroadcast.setForeground(Color.WHITE);
        btnOpenBroadcast.addActionListener(e -> openBroadcastDialog());
        controls.add(btnOpenBroadcast);

        JButton btnTheme = new JButton("Tối");
        btnTheme.setToolTipText("Chuyển Light / Dark Theme");
        btnTheme.addActionListener(e -> {
            darkMode = !darkMode;
            try {
                if (darkMode) FlatDarkLaf.setup();
                else FlatLightLaf.setup();
                FlatLaf.updateUI();
                SwingUtilities.updateComponentTreeUI(this);
                btnTheme.setText(darkMode ? "Sáng" : "Tối");
                lblTitle.setForeground(darkMode ? new Color(147, 197, 253) : COLOR_PRIMARY);
            } catch (Exception ignored) {
            }
        });
        controls.add(btnTheme);

        row1.add(controls, BorderLayout.EAST);

        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        row2.setOpaque(false);

        lblStatusBadge = createBadge("TCP: STOPPED", COLOR_DANGER);
        lblRmiBadge = createBadge("RMI: OFF", Color.GRAY);
        lblPgSyncBadge = createBadge("PG Sync: OFF", Color.GRAY);
        lblOnlineBadge = new JLabel("Online: 0 / Tổng: 0");
        lblOnlineBadge.setFont(FONT_TITLE);

        row2.add(lblStatusBadge);
        row2.add(lblRmiBadge);
        row2.add(lblPgSyncBadge);
        row2.add(Box.createHorizontalStrut(12));
        row2.add(lblOnlineBadge);

        wrapper.add(row1);
        wrapper.add(row2);
        return wrapper;
    }

    private JLabel createBadge(String text, Color bg) {
        JLabel badge = new JLabel("  " + text + "  ");
        badge.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        badge.setOpaque(true);
        badge.setBackground(bg);
        badge.setForeground(Color.WHITE);
        badge.setBorder(new EmptyBorder(3, 8, 3, 8));
        return badge;
    }

    private JPanel createClientsPanel() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(8, 8, 8, 8));

        String[] columns = {
                "Node", "Session ID", "Ver", "IP", "Port", "MSSV", "Username", "Họ Tên",
                "Quyền", "Login", "Thời Lượng", "Trạng Thái"
        };

        tableModelClients = new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        tableClients = new JTable(tableModelClients);
        tableClients.setRowHeight(26);
        tableClients.setFont(FONT_REGULAR);
        tableClients.getTableHeader().setFont(FONT_TITLE);
        tableClients.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(SwingConstants.CENTER);
        for (int col : new int[]{0, 2, 3, 4, 5, 8, 9, 10}) {
            tableClients.getColumnModel().getColumn(col).setCellRenderer(centerRenderer);
        }

        tableClients.getColumnModel().getColumn(11).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                setFont(FONT_TITLE);
                if (!isSelected) {
                    String status = String.valueOf(value);
                    if ("ONLINE".equalsIgnoreCase(status)) setForeground(COLOR_SUCCESS);
                    else if ("DISCONNECTED".equalsIgnoreCase(status)) setForeground(Color.GRAY);
                    else if ("KICKED".equalsIgnoreCase(status)) setForeground(COLOR_DANGER);
                    else if ("LOGOUT".equalsIgnoreCase(status)) setForeground(COLOR_WARNING);
                }
                return c;
            }
        });

        panel.add(new JScrollPane(tableClients), BorderLayout.CENTER);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 5));
        btnRefreshClients = new JButton("Làm Mới Cụm");
        btnRefreshClients.addActionListener(e -> refreshOnlineClients());
        toolbar.add(btnRefreshClients);

        JButton btnClearDisconnected = new JButton("Xóa Phiên Đã Thoát (Node này)");
        btnClearDisconnected.addActionListener(e -> {
            SessionManager.getInstance().removeDisconnectedSessions();
            refreshOnlineClients();
        });
        toolbar.add(btnClearDisconnected);

        btnKickClient = new JButton("KICK CLIENT ĐÃ CHỌN (CROSS-NODE)");
        btnKickClient.setFont(FONT_TITLE);
        btnKickClient.setBackground(COLOR_DANGER);
        btnKickClient.setForeground(Color.WHITE);
        btnKickClient.addActionListener(this::handleKickClient);
        toolbar.add(btnKickClient);

        panel.add(toolbar, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createSessionLogsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(8, 8, 8, 8));

        String[] cols = {"ID", "MSSV", "IP", "Port", "Đăng Nhập", "Đăng Xuất", "Trạng Thái"};
        sessionLogsModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable tbl = new JTable(sessionLogsModel);
        tbl.setRowHeight(25);
        panel.add(new JScrollPane(tbl), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton btnRefresh = new JButton("Tải 100 Bản Ghi Gần Nhất");
        btnRefresh.addActionListener(e -> refreshDbSessionLogs());
        bottom.add(btnRefresh);
        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createLogPanel() {
        JPanel logPanel = new JPanel(new BorderLayout(6, 6));
        logPanel.setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        filterBar.add(new JLabel("Mức độ:"));
        cbLogLevel = new JComboBox<>(new String[]{"ALL", "INFO", "WARNING", "SEVERE"});
        cbLogLevel.addActionListener(e -> applyLogFilter());
        filterBar.add(cbLogLevel);

        filterBar.add(new JLabel("Lọc từ khóa:"));
        txtLogSearch = new JTextField(18);
        txtLogSearch.addActionListener(e -> applyLogFilter());
        filterBar.add(txtLogSearch);

        JButton btnApplyFilter = new JButton("Lọc");
        btnApplyFilter.addActionListener(e -> applyLogFilter());
        filterBar.add(btnApplyFilter);

        JButton btnClearLog = new JButton("Xóa Log");
        btnClearLog.addActionListener(e -> {
            if (logAppender != null) logAppender.clearLogs();
        });
        filterBar.add(btnClearLog);

        logPanel.add(filterBar, BorderLayout.NORTH);

        txtLogArea = new JTextArea();
        txtLogArea.setEditable(false);
        txtLogArea.setFont(FONT_MONO);
        txtLogArea.setBackground(new Color(24, 24, 24));
        txtLogArea.setForeground(new Color(220, 220, 220));
        txtLogArea.setCaretColor(Color.WHITE);

        logPanel.add(new JScrollPane(txtLogArea), BorderLayout.CENTER);
        return logPanel;
    }

    private void applyLogFilter() {
        if (logAppender != null) {
            logAppender.setFilter(String.valueOf(cbLogLevel.getSelectedItem()), txtLogSearch.getText());
        }
    }

    private void startServerAction() {
        int port;
        try {
            port = Integer.parseInt(txtPort.getText().trim());
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Cổng phải là số nguyên hợp lệ.", "Lỗi cổng", JOptionPane.ERROR_MESSAGE);
            return;
        }

        btnStartServer.setEnabled(false);
        txtPort.setEnabled(false);

        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() throws Exception {
                config.setServerPort(port);
                tcpServer = new TcpServer(
                        port,
                        config.getServerMaxClients(),
                        config.getHeartbeatTimeoutMs(),
                        config.isTlsEnabled(),
                        config.getTlsKeystorePath(),
                        config.getTlsKeystorePassword()
                );
                ServerContext.getInstance().initialize(tcpServer);
                tcpServer.start();
                ServerContext.getInstance().startRmi();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    lblStatusBadge.setText("  TCP: RUNNING (" + port + (config.isTlsEnabled() ? " TLS" : "") + ")  ");
                    lblStatusBadge.setBackground(COLOR_SUCCESS);
                    updateClusterBadges();
                    btnStopServer.setEnabled(true);
                } catch (Exception e) {
                    lblStatusBadge.setText("  TCP: ERROR  ");
                    lblStatusBadge.setBackground(COLOR_DANGER);
                    btnStartServer.setEnabled(true);
                    txtPort.setEnabled(true);
                    JOptionPane.showMessageDialog(AdminDashboardFrame.this,
                            "Không thể khởi động máy chủ: " + e.getMessage(), "Lỗi khởi động", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private void stopServerAction() {
        btnStopServer.setEnabled(false);

        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                ServerContext.getInstance().stopRmi();
                if (tcpServer != null) {
                    tcpServer.stop();
                }
                return null;
            }

            @Override
            protected void done() {
                lblStatusBadge.setText("  TCP: STOPPED  ");
                lblStatusBadge.setBackground(COLOR_DANGER);
                updateClusterBadges();
                btnStartServer.setEnabled(true);
                txtPort.setEnabled(true);
                refreshOnlineClients();
            }
        };
        worker.execute();
    }

    private void updateClusterBadges() {
        boolean rmiUp = RmiServerManager.getInstance().isRunning();
        lblRmiBadge.setText(rmiUp ? "  RMI: ON (" + RmiServerManager.getInstance().getRunningPort() + ")  " : "  RMI: OFF  ");
        lblRmiBadge.setBackground(rmiUp ? COLOR_ACCENT : Color.GRAY);

        boolean pgUp = PostgresNotificationListener.getInstance().isListening();
        lblPgSyncBadge.setText(pgUp ? "  PG Sync: ACTIVE  " : "  PG Sync: OFF  ");
        lblPgSyncBadge.setBackground(pgUp ? COLOR_SUCCESS : COLOR_WARNING);
    }

    private void syncRegistrationWindowState() {
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return ServerContext.getInstance().getAdminService().isRegistrationOpen();
            }

            @Override
            protected void done() {
                try {
                    registrationOpen = Boolean.TRUE.equals(get());
                    updateRegButtonUi();
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void updateRegButtonUi() {
        if (registrationOpen) {
            btnRegWindowToggle.setText("Đợt ĐK: ĐANG MỞ");
            btnRegWindowToggle.setBackground(COLOR_SUCCESS);
        } else {
            btnRegWindowToggle.setText("Đợt ĐK: ĐÃ ĐÓNG");
            btnRegWindowToggle.setBackground(COLOR_DANGER);
        }
    }

    private void toggleRegistrationWindow() {
        boolean next = !registrationOpen;
        btnRegWindowToggle.setEnabled(false);
        new SwingWorker<OperationResultDto, Void>() {
            @Override
            protected OperationResultDto doInBackground() {
                return ServerContext.getInstance().getAdminService().setRegistrationOpenResult(next);
            }

            @Override
            protected void done() {
                btnRegWindowToggle.setEnabled(true);
                try {
                    OperationResultDto res = get();
                    if (res.isSuccess()) {
                        registrationOpen = next;
                        updateRegButtonUi();
                        JOptionPane.showMessageDialog(AdminDashboardFrame.this, res.getMessage(), "Thành công", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(AdminDashboardFrame.this, res.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(AdminDashboardFrame.this, e.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void refreshOnlineClients() {
        updateClusterBadges();
        new SwingWorker<List<ClientSessionDto>, Void>() {
            @Override
            protected List<ClientSessionDto> doInBackground() {
                return ServerContext.getInstance().getAdminService().getClusterSessions();
            }

            @Override
            protected void done() {
                try {
                    List<ClientSessionDto> sessions = get();
                    long onlineCount = sessions.stream().filter(s -> "ONLINE".equalsIgnoreCase(s.getStatus())).count();
                    lblOnlineBadge.setText(String.format("Online toàn cụm: %d / Tổng phiên: %d", onlineCount, sessions.size()));

                    int selectedRow = tableClients.getSelectedRow();
                    String selectedSessionId = (selectedRow >= 0 && selectedRow < tableModelClients.getRowCount()) ?
                            (String) tableModelClients.getValueAt(selectedRow, 1) : null;

                    tableModelClients.setRowCount(0);
                    int newSelectedRow = -1;

                    for (int i = 0; i < sessions.size(); i++) {
                        ClientSessionDto s = sessions.get(i);
                        String loginStr = s.getLoginTime() != null ? s.getLoginTime().format(timeFormatter) : "N/A";
                        tableModelClients.addRow(new Object[]{
                                s.getNodeName() != null ? s.getNodeName() : config.getNodeName(),
                                s.getSessionId(),
                                s.getClientVersion() != null ? s.getClientVersion() : "1.0.0",
                                s.getClientIp(),
                                s.getClientPort(),
                                s.getStudentId(),
                                s.getUsername(),
                                s.getFullName(),
                                s.getRole(),
                                loginStr,
                                s.getFormattedDuration(),
                                s.getStatus()
                        });

                        if (selectedSessionId != null && selectedSessionId.equals(s.getSessionId())) {
                            newSelectedRow = i;
                        }
                    }

                    if (newSelectedRow >= 0) {
                        tableClients.setRowSelectionInterval(newSelectedRow, newSelectedRow);
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void refreshDbSessionLogs() {
        new SwingWorker<List<SessionLog>, Void>() {
            @Override
            protected List<SessionLog> doInBackground() {
                return ServerContext.getInstance().getAdminService().getRecentSessionLogs(100);
            }

            @Override
            protected void done() {
                try {
                    sessionLogsModel.setRowCount(0);
                    for (SessionLog log : get()) {
                        sessionLogsModel.addRow(new Object[]{
                                log.getSessionId(),
                                log.getStudentId(),
                                log.getClientIp(),
                                log.getClientPort(),
                                log.getLoginTime() != null ? log.getLoginTime().format(dbTimeFormatter) : "",
                                log.getLogoutTime() != null ? log.getLogoutTime().format(dbTimeFormatter) : "",
                                log.getStatus()
                        });
                    }
                } catch (Exception ignored) {
                }
            }
        }.execute();
    }

    private void handleKickClient(ActionEvent event) {
        int selectedRow = tableClients.getSelectedRow();
        if (selectedRow < 0) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn một client trong bảng để ngắt kết nối.", "Chưa chọn client", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String nodeName = String.valueOf(tableModelClients.getValueAt(selectedRow, 0));
        String sessionId = String.valueOf(tableModelClients.getValueAt(selectedRow, 1));
        String studentId = String.valueOf(tableModelClients.getValueAt(selectedRow, 5));
        String username = String.valueOf(tableModelClients.getValueAt(selectedRow, 6));
        String status = String.valueOf(tableModelClients.getValueAt(selectedRow, 11));

        if (!"ONLINE".equalsIgnoreCase(status)) {
            JOptionPane.showMessageDialog(this, "Client này không trực tuyến (Trạng thái: " + status + ").",
                    "Không thể kick", JOptionPane.WARNING_MESSAGE);
            return;
        }

        int confirm = JOptionPane.showConfirmDialog(this,
                String.format("Bạn có chắc chắn muốn kick Client [%s] (Node: %s, User: %s / %s)?",
                        sessionId, nodeName, studentId, username),
                "Xác nhận Kick Client", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) return;

        String target = !"N/A".equals(studentId) ? studentId : sessionId;
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return ServerContext.getInstance().getAdminService()
                        .kickClientAcrossCluster(target, "Bạn đã bị quản trị viên đá khỏi hệ thống.");
            }

            @Override
            protected void done() {
                try {
                    if (Boolean.TRUE.equals(get())) {
                        JOptionPane.showMessageDialog(AdminDashboardFrame.this, "Đã ngắt kết nối client thành công.",
                                "Thành công", JOptionPane.INFORMATION_MESSAGE);
                        refreshOnlineClients();
                    } else {
                        JOptionPane.showMessageDialog(AdminDashboardFrame.this, "Không thể kick client.",
                                "Thất bại", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(AdminDashboardFrame.this, e.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void openBroadcastDialog() {
        JDialog dialog = new JDialog(this, "📢 Phát Thông Báo Toàn Trường (Cluster Broadcast)", true);
        dialog.setSize(540, 420);
        dialog.setLocationRelativeTo(this);
        dialog.setLayout(new BorderLayout(10, 10));

        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setBorder(new EmptyBorder(15, 20, 15, 20));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(6, 6, 6, 6);

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.3;
        formPanel.add(new JLabel("Cơ quan phát:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.7;
        JTextField txtSender = new JTextField("Ban Đào Tạo - Học Viện");
        formPanel.add(txtSender, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0.3;
        formPanel.add(new JLabel("Mức độ thông báo:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.7;
        JComboBox<String> cbLevel = new JComboBox<>(new String[]{
                "INFO - Tin tức / Nhắc nhở",
                "WARNING - Lưu ý quan trọng",
                "URGENT - Khẩn cấp / Thay đổi lịch"
        });
        formPanel.add(cbLevel, gbc);

        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0.3;
        formPanel.add(new JLabel("Tiêu đề thông báo:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.7;
        JTextField txtTitle = new JTextField();
        formPanel.add(txtTitle, gbc);

        gbc.gridx = 0; gbc.gridy = 3; gbc.weightx = 0.3;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        formPanel.add(new JLabel("Nội dung thông báo:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.7; gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        JTextArea txtContent = new JTextArea(5, 25);
        txtContent.setLineWrap(true);
        txtContent.setWrapStyleWord(true);
        formPanel.add(new JScrollPane(txtContent), gbc);

        dialog.add(formPanel, BorderLayout.CENTER);

        JPanel btnPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 10));
        JButton btnCancel = new JButton("Hủy bỏ");
        btnCancel.addActionListener(e -> dialog.dispose());
        btnPanel.add(btnCancel);

        JButton btnSend = new JButton("PHÁT THÔNG BÁO TỚI TẤT CẢ NODES");
        btnSend.setFont(FONT_TITLE);
        btnSend.setBackground(COLOR_ACCENT);
        btnSend.setForeground(Color.WHITE);
        btnSend.addActionListener(e -> {
            String title = txtTitle.getText().trim();
            String content = txtContent.getText().trim();
            String sender = txtSender.getText().trim();
            String levelStr = cbLevel.getSelectedIndex() == 1 ? "WARNING" : (cbLevel.getSelectedIndex() == 2 ? "URGENT" : "INFO");

            if (title.isEmpty() || content.isEmpty()) {
                JOptionPane.showMessageDialog(dialog, "Vui lòng nhập tiêu đề và nội dung.", "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
                return;
            }

            AnnouncementDto dto = new AnnouncementDto(title, content, sender, levelStr);
            btnSend.setEnabled(false);

            new SwingWorker<Response, Void>() {
                @Override
                protected Response doInBackground() {
                    return ServerContext.getInstance().getAdminService().broadcastAnnouncement(dto, null);
                }

                @Override
                protected void done() {
                    btnSend.setEnabled(true);
                    try {
                        Response res = get();
                        if (res != null && res.isSuccess()) {
                            JOptionPane.showMessageDialog(dialog, "Đã phát thông báo thành công!", "Phát thành công", JOptionPane.INFORMATION_MESSAGE);
                            dialog.dispose();
                        } else {
                            JOptionPane.showMessageDialog(dialog, "Lỗi: " + (res != null ? res.getMessage() : "Unknown"), "Lỗi", JOptionPane.ERROR_MESSAGE);
                        }
                    } catch (Exception ex) {
                        JOptionPane.showMessageDialog(dialog, "Lỗi: " + ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
        });
        btnPanel.add(btnSend);

        dialog.add(btnPanel, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }

    private void handleExit() {
        int confirm = JOptionPane.showConfirmDialog(this,
                "Đóng bảng điều khiển sẽ dừng toàn bộ máy chủ (TCP + RMI) và ngắt kết nối tất cả client.\nBạn có chắc chắn muốn thoát?",
                "Xác nhận thoát", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

        if (confirm == JOptionPane.YES_OPTION) {
            if (autoRefreshTimer != null) {
                autoRefreshTimer.stop();
            }
            ServerContext.getInstance().stopRmi();
            if (tcpServer != null && tcpServer.isRunning()) {
                tcpServer.stop();
            }
            dispose();
            System.exit(0);
        }
    }

    public static void main(String[] args) {
        ServerConfig.getInstance().applyCliArgs(args);
        SwingUtilities.invokeLater(() -> {
            try {
                AdminDashboardFrame frame = new AdminDashboardFrame();
                frame.setVisible(true);
            } catch (Throwable t) {
                t.printStackTrace();
                String dbUrl = ServerConfig.getInstance().getDbUrl();
                String details = t.getCause() != null ? t.getCause().getMessage() : t.getMessage();
                JOptionPane.showMessageDialog(null,
                        "Không thể khởi động Server Dashboard!\n\n" +
                        "Database URL: " + dbUrl + "\n" +
                        "Chi tiết lỗi: " + details + "\n\n" +
                        "Kiểm tra lại:\n" +
                        "1. IP máy chủ PostgreSQL có đúng không\n" +
                        "2. Máy chủ PostgreSQL đã mở Firewall cổng 5432 chưa\n" +
                        "3. Hai máy có đang dùng chung mạng và ping được nhau không",
                        "Lỗi Khởi Động Server",
                        JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}
