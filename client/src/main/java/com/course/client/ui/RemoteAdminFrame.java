package com.course.client.ui;

import com.course.client.ui.util.UiUtil;
import com.course.common.constants.AppConstants;
import com.course.common.dto.AnnouncementDto;
import com.course.common.dto.ClientSessionDto;
import com.course.common.dto.OperationResultDto;
import com.course.common.dto.ServerStatusDto;
import com.course.common.model.Course;
import com.course.common.model.SessionLog;
import com.course.common.model.User;
import com.course.common.rmi.AdminRemoteService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Standalone Remote Administration Console communicating 100% over Java RMI (AdminRemoteService).
 * Contains zero JDBC drivers or DB credentials.
 */
public class RemoteAdminFrame extends JFrame {
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss");

    private AdminRemoteService adminService;
    private String authToken;

    // Connection Bar
    private final JTextField txtHost;
    private final JTextField txtRmiPort;
    private final JTextField txtUsername;
    private final JPasswordField txtPassword;
    private final JButton btnConnect;
    private final JButton btnDisconnect;
    private final JLabel lblConnBadge;

    // Tab 1: Cluster Overview & Sessions
    private JPanel clusterCardsPanel;
    private DefaultTableModel sessionsModel;
    private JTable tableSessions;

    // Tab 2: Courses CRUD & Registration Toggle
    private DefaultTableModel coursesModel;
    private JTable tableCourses;
    private JButton btnToggleRegWindow;
    private boolean registrationOpen = true;
    private final List<Course> cachedCourses = new ArrayList<>();

    // Tab 3: Users
    private DefaultTableModel usersModel;
    private JTable tableUsers;
    private JTextField txtUserFilter;
    private final List<User> cachedUsers = new ArrayList<>();

    // Tab 4: Announcement
    private JTextField txtAnnSender;
    private JComboBox<String> cbAnnLevel;
    private JTextField txtAnnTitle;
    private JTextArea txtAnnContent;

    // Tab 5: Session Logs
    private DefaultTableModel logsModel;

    private final JTabbedPane tabbedPane;

    public RemoteAdminFrame(String defaultHost, int defaultRmiPort) {
        UiUtil.setupLookAndFeel();
        setTitle("Quản Trị Hệ Thống Từ Xa - Java RMI Console");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1160, 740);
        setMinimumSize(new Dimension(980, 620));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout(10, 10));
        root.setBorder(new EmptyBorder(10, 12, 10, 12));
        setContentPane(root);

        // Top Connection Bar
        JPanel connBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        connBar.setBorder(BorderFactory.createTitledBorder(
                BorderFactory.createLineBorder(UiUtil.getBorderColor()),
                "Kết Nối Java RMI Registry (AdminRemoteService)",
                TitledBorder.LEFT, TitledBorder.TOP, UiUtil.TITLE_FONT, UiUtil.getHeadingColor()));

        connBar.add(new JLabel("RMI Host:"));
        txtHost = new JTextField(defaultHost != null ? defaultHost : "127.0.0.1", 11);
        connBar.add(txtHost);

        connBar.add(new JLabel("Port:"));
        txtRmiPort = new JTextField(String.valueOf(defaultRmiPort > 0 ? defaultRmiPort : 1099), 5);
        connBar.add(txtRmiPort);

        connBar.add(new JLabel("Admin:"));
        txtUsername = new JTextField("admin", 8);
        connBar.add(txtUsername);

        connBar.add(new JLabel("Mật khẩu:"));
        txtPassword = new JPasswordField(9);
        txtPassword.putClientProperty("JTextField.placeholderText", "Mật khẩu admin");
        connBar.add(txtPassword);

        btnConnect = new JButton("Kết Nối RMI");
        btnConnect.setBackground(UiUtil.COLOR_SUCCESS_GREEN);
        btnConnect.setForeground(Color.WHITE);
        btnConnect.setFont(UiUtil.TITLE_FONT);
        btnConnect.addActionListener(e -> connectRmi());
        connBar.add(btnConnect);

        btnDisconnect = new JButton("Ngắt");
        btnDisconnect.setBackground(UiUtil.COLOR_DANGER_RED);
        btnDisconnect.setForeground(Color.WHITE);
        btnDisconnect.setEnabled(false);
        btnDisconnect.addActionListener(e -> disconnectRmi());
        connBar.add(btnDisconnect);

        lblConnBadge = new JLabel("  CHƯA KẾT NỐI  ");
        lblConnBadge.setOpaque(true);
        lblConnBadge.setBackground(Color.GRAY);
        lblConnBadge.setForeground(Color.WHITE);
        lblConnBadge.setFont(UiUtil.SMALL_FONT);
        lblConnBadge.setBorder(new EmptyBorder(4, 8, 4, 8));
        connBar.add(lblConnBadge);

        JButton btnTheme = new JButton(UiUtil.isDarkMode() ? "Sáng" : "Tối");
        btnTheme.addActionListener(e -> {
            UiUtil.toggleTheme(this);
            btnTheme.setText(UiUtil.isDarkMode() ? "Sáng" : "Tối");
        });
        connBar.add(btnTheme);

        root.add(connBar, BorderLayout.NORTH);

        // Tabs
        tabbedPane = new JTabbedPane();
        tabbedPane.setFont(UiUtil.TITLE_FONT);
        tabbedPane.addTab("Cụm Server & Phiên Online", createClusterSessionsTab());
        tabbedPane.addTab("Quản Lý Học Phần (CRUD)", createCoursesTab());
        tabbedPane.addTab("Quản Lý Tài Khoản", createUsersTab());
        tabbedPane.addTab("Phát Thông Báo Toàn Cụm", createAnnouncementTab());
        tabbedPane.addTab("Lịch Sử Phiên (DB)", createLogsTab());
        tabbedPane.setEnabled(false);

        root.add(tabbedPane, BorderLayout.CENTER);
    }

    private JPanel createClusterSessionsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(8, 8, 8, 8));

        clusterCardsPanel = new JPanel(new GridLayout(1, 0, 10, 8));
        clusterCardsPanel.setPreferredSize(new Dimension(100, 92));
        panel.add(clusterCardsPanel, BorderLayout.NORTH);

        String[] cols = {"Node", "Session ID", "MSSV", "Username", "Họ Tên", "IP:Port", "Quyền", "Thời Lượng", "Trạng Thái"};
        sessionsModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        tableSessions = new JTable(sessionsModel);
        tableSessions.setRowHeight(26);
        tableSessions.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        panel.add(new JScrollPane(tableSessions), BorderLayout.CENTER);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 4));
        JButton btnRefresh = new JButton("Làm mới toàn cụm");
        btnRefresh.addActionListener(e -> refreshClusterData());
        toolbar.add(btnRefresh);

        JButton btnKick = new JButton("Kick Client (Toàn Cụm)");
        btnKick.setBackground(UiUtil.COLOR_DANGER_RED);
        btnKick.setForeground(Color.WHITE);
        btnKick.setFont(UiUtil.TITLE_FONT);
        btnKick.addActionListener(e -> kickSelectedSession());
        toolbar.add(btnKick);

        panel.add(toolbar, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createCoursesTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel topBar = new JPanel(new BorderLayout());
        JLabel lbl = new JLabel("Danh mục Lớp Học Phần & Trạng thái Đợt Đăng Ký");
        lbl.setFont(UiUtil.TITLE_FONT);
        topBar.add(lbl, BorderLayout.WEST);

        btnToggleRegWindow = new JButton("Đợt ĐK: ĐANG MỞ (Bấm để Đóng)");
        btnToggleRegWindow.setBackground(UiUtil.COLOR_SUCCESS_GREEN);
        btnToggleRegWindow.setForeground(Color.WHITE);
        btnToggleRegWindow.setFont(UiUtil.TITLE_FONT);
        btnToggleRegWindow.addActionListener(e -> toggleRegistrationWindow());
        topBar.add(btnToggleRegWindow, BorderLayout.EAST);
        panel.add(topBar, BorderLayout.NORTH);

        String[] cols = {"Mã lớp HP", "Mã môn", "Tên học phần", "TC", "Giảng viên", "Thứ", "Tiết", "Phòng", "Đã ĐK / Tổng", "Còn lại"};
        coursesModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        tableCourses = new JTable(coursesModel);
        tableCourses.setRowHeight(26);
        tableCourses.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        panel.add(new JScrollPane(tableCourses), BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        JButton btnRefresh = new JButton("Làm mới");
        btnRefresh.addActionListener(e -> refreshCourses());
        actions.add(btnRefresh);

        JButton btnStudents = new JButton("Xem DS Sinh Viên");
        btnStudents.addActionListener(e -> viewCourseStudents());
        actions.add(btnStudents);

        JButton btnAdd = new JButton("+ Thêm Lớp HP");
        btnAdd.setBackground(UiUtil.COLOR_ACCENT);
        btnAdd.setForeground(Color.WHITE);
        btnAdd.addActionListener(e -> openCourseDialog(null));
        actions.add(btnAdd);

        JButton btnEdit = new JButton("Sửa Lớp HP");
        btnEdit.addActionListener(e -> {
            int row = tableCourses.getSelectedRow();
            if (row < 0 || row >= cachedCourses.size()) {
                UiUtil.showWarning(this, "Vui lòng chọn lớp học phần cần sửa.", "Chưa chọn");
                return;
            }
            openCourseDialog(cachedCourses.get(row));
        });
        actions.add(btnEdit);

        JButton btnDelete = new JButton("Xóa Lớp HP");
        btnDelete.setBackground(UiUtil.COLOR_DANGER_RED);
        btnDelete.setForeground(Color.WHITE);
        btnDelete.addActionListener(e -> deleteSelectedCourse());
        actions.add(btnDelete);

        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createUsersTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        top.add(new JLabel("Tìm nhanh:"));
        txtUserFilter = new JTextField(20);
        txtUserFilter.putClientProperty("JTextField.placeholderText", "MSSV, username, họ tên...");
        txtUserFilter.addActionListener(e -> renderUsersTable());
        top.add(txtUserFilter);

        JButton btnFilter = new JButton("Lọc");
        btnFilter.addActionListener(e -> renderUsersTable());
        top.add(btnFilter);

        JButton btnRefresh = new JButton("Tải lại");
        btnRefresh.addActionListener(e -> refreshUsers());
        top.add(btnRefresh);
        panel.add(top, BorderLayout.NORTH);

        String[] cols = {"MSSV / ID", "Username", "Họ Tên", "Email", "Lớp", "Quyền", "Trạng Thái"};
        usersModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        tableUsers = new JTable(usersModel);
        tableUsers.setRowHeight(26);
        tableUsers.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        panel.add(new JScrollPane(tableUsers), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 4));
        JButton btnBlock = new JButton("Khóa Tài Khoản");
        btnBlock.setBackground(UiUtil.COLOR_WARNING_AMBER);
        btnBlock.setForeground(Color.WHITE);
        btnBlock.addActionListener(e -> toggleSelectedUser(true));
        bottom.add(btnBlock);

        JButton btnUnblock = new JButton("Mở Khóa Tài Khoản");
        btnUnblock.setBackground(UiUtil.COLOR_SUCCESS_GREEN);
        btnUnblock.setForeground(Color.WHITE);
        btnUnblock.addActionListener(e -> toggleSelectedUser(false));
        bottom.add(btnUnblock);
        panel.add(bottom, BorderLayout.SOUTH);

        return panel;
    }

    private JPanel createAnnouncementTab() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(new EmptyBorder(20, 40, 20, 40));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(8, 8, 8, 8);

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.25;
        panel.add(new JLabel("Cơ quan phát:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.75;
        txtAnnSender = new JTextField("Ban Đào Tạo - RMI Remote Admin");
        panel.add(txtAnnSender, gbc);

        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0.25;
        panel.add(new JLabel("Mức độ:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.75;
        cbAnnLevel = new JComboBox<>(new String[]{"INFO", "WARNING", "URGENT"});
        panel.add(cbAnnLevel, gbc);

        gbc.gridx = 0; gbc.gridy = 2; gbc.weightx = 0.25;
        panel.add(new JLabel("Tiêu đề:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.75;
        txtAnnTitle = new JTextField();
        panel.add(txtAnnTitle, gbc);

        gbc.gridx = 0; gbc.gridy = 3; gbc.weightx = 0.25;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        panel.add(new JLabel("Nội dung:"), gbc);
        gbc.gridx = 1; gbc.weightx = 0.75; gbc.weighty = 1.0; gbc.fill = GridBagConstraints.BOTH;
        txtAnnContent = new JTextArea(6, 30);
        txtAnnContent.setLineWrap(true);
        txtAnnContent.setWrapStyleWord(true);
        panel.add(new JScrollPane(txtAnnContent), gbc);

        gbc.gridx = 1; gbc.gridy = 4; gbc.weighty = 0; gbc.fill = GridBagConstraints.NONE; gbc.anchor = GridBagConstraints.EAST;
        JButton btnSend = new JButton("Phát Thông Báo Tới Toàn Cụm (RMI -> PG NOTIFY)");
        btnSend.setBackground(UiUtil.COLOR_ACCENT);
        btnSend.setForeground(Color.WHITE);
        btnSend.setFont(UiUtil.TITLE_FONT);
        btnSend.addActionListener(e -> sendAnnouncement());
        panel.add(btnSend, gbc);

        return panel;
    }

    private JPanel createLogsTab() {
        JPanel panel = new JPanel(new BorderLayout(8, 8));
        panel.setBorder(new EmptyBorder(8, 8, 8, 8));

        String[] cols = {"Log ID", "MSSV", "IP", "Port", "Login Time", "Logout Time", "Trạng Thái"};
        logsModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        JTable tableLogs = new JTable(logsModel);
        tableLogs.setRowHeight(25);
        panel.add(new JScrollPane(tableLogs), BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton btnRefresh = new JButton("Tải 100 log gần nhất");
        btnRefresh.addActionListener(e -> refreshLogs());
        bottom.add(btnRefresh);
        panel.add(bottom, BorderLayout.SOUTH);

        return panel;
    }

    private void connectRmi() {
        String host = txtHost.getText().trim();
        int port;
        try {
            port = Integer.parseInt(txtRmiPort.getText().trim());
        } catch (NumberFormatException e) {
            UiUtil.showWarning(this, "Cổng RMI không hợp lệ.", "Lỗi");
            return;
        }
        String user = txtUsername.getText().trim();
        String pass = new String(txtPassword.getPassword());
        if (host.isEmpty() || user.isEmpty() || pass.isEmpty()) {
            UiUtil.showWarning(this, "Vui lòng nhập đầy đủ Host, Port, Username và Mật khẩu Admin.", "Thiếu thông tin");
            return;
        }

        btnConnect.setEnabled(false);
        lblConnBadge.setText("  ĐANG KẾT NỐI...  ");
        lblConnBadge.setBackground(UiUtil.COLOR_WARNING_AMBER);

        new SwingWorker<String, Void>() {
            private AdminRemoteService stub;

            @Override
            protected String doInBackground() throws Exception {
                Registry registry = LocateRegistry.getRegistry(host, port);
                stub = (AdminRemoteService) registry.lookup(AppConstants.RMI_ADMIN_SERVICE_NAME);
                return stub.authenticateAdmin(user, pass);
            }

            @Override
            protected void done() {
                try {
                    authToken = get();
                    adminService = stub;
                    lblConnBadge.setText("  RMI CONNECTED  ");
                    lblConnBadge.setBackground(UiUtil.COLOR_SUCCESS_GREEN);
                    btnDisconnect.setEnabled(true);
                    tabbedPane.setEnabled(true);
                    refreshAll();
                } catch (Exception e) {
                    btnConnect.setEnabled(true);
                    lblConnBadge.setText("  LỖI KẾT NỐI  ");
                    lblConnBadge.setBackground(UiUtil.COLOR_DANGER_RED);
                    UiUtil.showError(RemoteAdminFrame.this, "Kết nối RMI thất bại: " + e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void disconnectRmi() {
        final AdminRemoteService svc = adminService;
        final String tok = authToken;
        adminService = null;
        authToken = null;
        btnConnect.setEnabled(true);
        btnDisconnect.setEnabled(false);
        tabbedPane.setEnabled(false);
        lblConnBadge.setText("  CHƯA KẾT NỐI  ");
        lblConnBadge.setBackground(Color.GRAY);

        if (svc != null && tok != null) {
            new Thread(() -> {
                try {
                    svc.logoutAdmin(tok);
                } catch (Exception ignored) {
                }
            }).start();
        }
    }

    private void refreshAll() {
        refreshClusterData();
        refreshCourses();
        refreshUsers();
        refreshLogs();
    }

    private void refreshClusterData() {
        if (adminService == null || authToken == null) return;
        new SwingWorker<ClusterSnapshot, Void>() {
            @Override
            protected ClusterSnapshot doInBackground() throws Exception {
                List<ServerStatusDto> statuses = adminService.getClusterStatuses(authToken);
                List<ClientSessionDto> sessions = adminService.getClusterSessions(authToken);
                return new ClusterSnapshot(statuses, sessions);
            }

            @Override
            protected void done() {
                try {
                    ClusterSnapshot snap = get();
                    clusterCardsPanel.removeAll();
                    for (ServerStatusDto st : snap.statuses) {
                        JPanel card = new JPanel(new GridLayout(3, 1, 2, 2));
                        card.setBorder(BorderFactory.createCompoundBorder(
                                BorderFactory.createLineBorder(st.isRunning() ? UiUtil.COLOR_SUCCESS_GREEN : UiUtil.COLOR_DANGER_RED, 1),
                                new EmptyBorder(6, 10, 6, 10)));
                        JLabel l1 = new JLabel(String.format("%s  •  %s", st.getNodeName(), st.isRunning() ? "RUNNING" : "STOPPED"));
                        l1.setFont(UiUtil.TITLE_FONT);
                        l1.setForeground(st.isRunning() ? UiUtil.COLOR_SUCCESS_GREEN : UiUtil.COLOR_DANGER_RED);
                        JLabel l2 = new JLabel(String.format("TCP: %d  |  RMI: %d (%s)", st.getPort(), st.getRmiPort(), st.isRmiRunning() ? "ON" : "OFF"));
                        JLabel l3 = new JLabel(String.format("Online: %d / %d  |  PG Sync: %s",
                                st.getOnlineClientsCount(), st.getMaxClients(), st.isPgSyncActive() ? "ACTIVE" : "OFF"));
                        card.add(l1);
                        card.add(l2);
                        card.add(l3);
                        clusterCardsPanel.add(card);
                    }
                    clusterCardsPanel.revalidate();
                    clusterCardsPanel.repaint();

                    sessionsModel.setRowCount(0);
                    for (ClientSessionDto s : snap.sessions) {
                        sessionsModel.addRow(new Object[]{
                                s.getNodeName(),
                                s.getSessionId(),
                                s.getStudentId(),
                                s.getUsername(),
                                s.getFullName(),
                                s.getClientIp() + ":" + s.getClientPort(),
                                s.getRole(),
                                s.getFormattedDuration(),
                                s.getStatus()
                        });
                    }
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, "Lỗi tải dữ liệu cụm: " + e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void kickSelectedSession() {
        int row = tableSessions.getSelectedRow();
        if (row < 0) {
            UiUtil.showWarning(this, "Vui lòng chọn phiên cần kick.", "Chưa chọn");
            return;
        }
        String sessionId = String.valueOf(sessionsModel.getValueAt(row, 1));
        String studentId = String.valueOf(sessionsModel.getValueAt(row, 2));
        String target = !"N/A".equals(studentId) ? studentId : sessionId;

        new SwingWorker<OperationResultDto, Void>() {
            @Override
            protected OperationResultDto doInBackground() throws Exception {
                return adminService.kickClientAcrossCluster(authToken, target, "Bị quản trị viên ngắt kết nối qua Java RMI.");
            }

            @Override
            protected void done() {
                try {
                    OperationResultDto res = get();
                    if (res.isSuccess()) {
                        UiUtil.showInfo(RemoteAdminFrame.this, res.getMessage(), "Thành công");
                        refreshClusterData();
                    } else {
                        UiUtil.showError(RemoteAdminFrame.this, res.getMessage(), "Thất bại");
                    }
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void refreshCourses() {
        if (adminService == null || authToken == null) return;
        new SwingWorker<CoursesSnapshot, Void>() {
            @Override
            protected CoursesSnapshot doInBackground() throws Exception {
                return new CoursesSnapshot(
                        adminService.getAllCourses(authToken),
                        adminService.isRegistrationOpen(authToken)
                );
            }

            @Override
            protected void done() {
                try {
                    CoursesSnapshot snap = get();
                    cachedCourses.clear();
                    cachedCourses.addAll(snap.courses);
                    coursesModel.setRowCount(0);
                    for (Course c : snap.courses) {
                        int enrolled = c.getMaxSlots() - c.getRemainingSlots();
                        coursesModel.addRow(new Object[]{
                                c.getCourseId(),
                                c.getSubjectCode(),
                                c.getCourseName(),
                                c.getCredits(),
                                c.getLecturerName(),
                                AppConstants.getDayName(c.getDayOfWeek()),
                                c.getStartPeriod() + "-" + c.getEndPeriod(),
                                c.getRoom(),
                                enrolled + " / " + c.getMaxSlots(),
                                c.getRemainingSlots()
                        });
                    }
                    registrationOpen = snap.regOpen;
                    updateRegToggleButton();
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, "Lỗi tải danh sách học phần: " + e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void updateRegToggleButton() {
        if (registrationOpen) {
            btnToggleRegWindow.setText("Đợt ĐK: ĐANG MỞ (Bấm để Đóng)");
            btnToggleRegWindow.setBackground(UiUtil.COLOR_SUCCESS_GREEN);
        } else {
            btnToggleRegWindow.setText("Đợt ĐK: ĐÃ ĐÓNG (Bấm để Mở)");
            btnToggleRegWindow.setBackground(UiUtil.COLOR_DANGER_RED);
        }
    }

    private void toggleRegistrationWindow() {
        if (adminService == null || authToken == null) return;
        boolean nextState = !registrationOpen;
        new SwingWorker<OperationResultDto, Void>() {
            @Override
            protected OperationResultDto doInBackground() throws Exception {
                return adminService.setRegistrationOpen(authToken, nextState);
            }

            @Override
            protected void done() {
                try {
                    OperationResultDto res = get();
                    if (res.isSuccess()) {
                        registrationOpen = nextState;
                        updateRegToggleButton();
                        UiUtil.showInfo(RemoteAdminFrame.this, res.getMessage(), "Thành công");
                    } else {
                        UiUtil.showError(RemoteAdminFrame.this, res.getMessage(), "Lỗi");
                    }
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void openCourseDialog(Course existing) {
        boolean isEdit = existing != null;
        JDialog dialog = new JDialog(this, isEdit ? "Cập Nhật Lớp Học Phần" : "Thêm Lớp Học Phần Mới", true);
        dialog.setSize(460, 440);
        dialog.setLocationRelativeTo(this);
        dialog.setLayout(new BorderLayout(10, 10));

        JPanel form = new JPanel(new GridLayout(10, 2, 8, 8));
        form.setBorder(new EmptyBorder(12, 16, 8, 16));

        JTextField txtId = new JTextField(isEdit ? existing.getCourseId() : "");
        txtId.setEditable(!isEdit);
        JTextField txtSubj = new JTextField(isEdit ? existing.getSubjectCode() : "");
        JTextField txtName = new JTextField(isEdit ? existing.getCourseName() : "");
        JTextField txtLect = new JTextField(isEdit ? existing.getLecturerName() : "");
        JSpinner spDay = new JSpinner(new SpinnerNumberModel(isEdit ? existing.getDayOfWeek() : 2, 2, 8, 1));
        JSpinner spStart = new JSpinner(new SpinnerNumberModel(isEdit ? existing.getStartPeriod() : 1, 1, 10, 1));
        JSpinner spEnd = new JSpinner(new SpinnerNumberModel(isEdit ? existing.getEndPeriod() : 3, 1, 10, 1));
        JTextField txtRoom = new JTextField(isEdit && existing.getRoom() != null ? existing.getRoom() : "");
        JSpinner spMax = new JSpinner(new SpinnerNumberModel(isEdit ? existing.getMaxSlots() : 40, 1, 500, 1));
        JSpinner spCredits = new JSpinner(new SpinnerNumberModel(isEdit ? existing.getCredits() : 3, 1, 10, 1));

        form.add(new JLabel("Mã lớp HP (*):")); form.add(txtId);
        form.add(new JLabel("Mã môn (*):")); form.add(txtSubj);
        form.add(new JLabel("Tên học phần (*):")); form.add(txtName);
        form.add(new JLabel("Giảng viên (*):")); form.add(txtLect);
        form.add(new JLabel("Thứ (2..8):")); form.add(spDay);
        form.add(new JLabel("Tiết bắt đầu:")); form.add(spStart);
        form.add(new JLabel("Tiết kết thúc:")); form.add(spEnd);
        form.add(new JLabel("Phòng học:")); form.add(txtRoom);
        form.add(new JLabel("Sĩ số tối đa:")); form.add(spMax);
        form.add(new JLabel("Số tín chỉ:")); form.add(spCredits);
        dialog.add(form, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton btnCancel = new JButton("Hủy");
        btnCancel.addActionListener(e -> dialog.dispose());
        JButton btnSave = new JButton("Lưu");
        btnSave.setBackground(UiUtil.PRIMARY_COLOR);
        btnSave.setForeground(Color.WHITE);
        btnSave.addActionListener(e -> {
            int maxSlots = (Integer) spMax.getValue();
            int remaining = isEdit ? Math.min(maxSlots, existing.getRemainingSlots()) : maxSlots;
            Course c = new Course(
                    txtId.getText().trim(),
                    txtSubj.getText().trim(),
                    txtName.getText().trim(),
                    txtLect.getText().trim(),
                    (Integer) spDay.getValue(),
                    (Integer) spStart.getValue(),
                    (Integer) spEnd.getValue(),
                    txtRoom.getText().trim(),
                    maxSlots,
                    remaining,
                    (Integer) spCredits.getValue(),
                    null
            );
            new SwingWorker<OperationResultDto, Void>() {
                @Override
                protected OperationResultDto doInBackground() throws Exception {
                    return isEdit ? adminService.updateCourse(authToken, c) : adminService.createCourse(authToken, c);
                }

                @Override
                protected void done() {
                    try {
                        OperationResultDto res = get();
                        if (res.isSuccess()) {
                            UiUtil.showInfo(dialog, res.getMessage(), "Thành công");
                            dialog.dispose();
                            refreshCourses();
                        } else {
                            UiUtil.showError(dialog, res.getMessage(), "Lỗi");
                        }
                    } catch (Exception ex) {
                        UiUtil.showError(dialog, ex.getMessage(), "Lỗi RMI");
                    }
                }
            }.execute();
        });
        actions.add(btnCancel);
        actions.add(btnSave);
        dialog.add(actions, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }

    private void deleteSelectedCourse() {
        int row = tableCourses.getSelectedRow();
        if (row < 0) {
            UiUtil.showWarning(this, "Chọn lớp học phần cần xóa.", "Chưa chọn");
            return;
        }
        String courseId = String.valueOf(coursesModel.getValueAt(row, 0));
        int confirm = JOptionPane.showConfirmDialog(this, "Xóa lớp học phần " + courseId + "?",
                "Xác nhận xóa", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        new SwingWorker<OperationResultDto, Void>() {
            @Override
            protected OperationResultDto doInBackground() throws Exception {
                return adminService.deleteCourse(authToken, courseId);
            }

            @Override
            protected void done() {
                try {
                    OperationResultDto res = get();
                    if (res.isSuccess()) {
                        UiUtil.showInfo(RemoteAdminFrame.this, res.getMessage(), "Thành công");
                        refreshCourses();
                    } else {
                        UiUtil.showError(RemoteAdminFrame.this, res.getMessage(), "Không thể xóa");
                    }
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void viewCourseStudents() {
        int row = tableCourses.getSelectedRow();
        if (row < 0) {
            UiUtil.showWarning(this, "Chọn một lớp học phần để xem danh sách sinh viên.", "Chưa chọn");
            return;
        }
        String courseId = String.valueOf(coursesModel.getValueAt(row, 0));
        new SwingWorker<List<User>, Void>() {
            @Override
            protected List<User> doInBackground() throws Exception {
                return adminService.getEnrolledStudents(authToken, courseId);
            }

            @Override
            protected void done() {
                try {
                    List<User> list = get();
                    DefaultTableModel model = new DefaultTableModel(new String[]{"MSSV", "Họ Tên", "Lớp", "Email"}, 0);
                    for (User u : list) {
                        model.addRow(new Object[]{u.getStudentId(), u.getFullName(), u.getClassName(), u.getEmail()});
                    }
                    JTable tbl = new JTable(model);
                    tbl.setRowHeight(24);
                    JScrollPane sp = new JScrollPane(tbl);
                    sp.setPreferredSize(new Dimension(560, 280));
                    JOptionPane.showMessageDialog(RemoteAdminFrame.this, sp,
                            "Sinh viên đã đăng ký: " + courseId + " (" + list.size() + " SV)",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void refreshUsers() {
        if (adminService == null || authToken == null) return;
        new SwingWorker<List<User>, Void>() {
            @Override
            protected List<User> doInBackground() throws Exception {
                return adminService.getAllUsers(authToken);
            }

            @Override
            protected void done() {
                try {
                    cachedUsers.clear();
                    cachedUsers.addAll(get());
                    renderUsersTable();
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void renderUsersTable() {
        String q = txtUserFilter.getText().trim().toLowerCase();
        usersModel.setRowCount(0);
        for (User u : cachedUsers) {
            if (!q.isEmpty()) {
                boolean match = u.getStudentId().toLowerCase().contains(q)
                        || u.getUsername().toLowerCase().contains(q)
                        || u.getFullName().toLowerCase().contains(q)
                        || (u.getEmail() != null && u.getEmail().toLowerCase().contains(q));
                if (!match) continue;
            }
            usersModel.addRow(new Object[]{
                    u.getStudentId(), u.getUsername(), u.getFullName(), u.getEmail(),
                    u.getClassName(), u.getRole(), u.isActive() ? "HOẠT ĐỘNG" : "BỊ KHÓA"
            });
        }
    }

    private void toggleSelectedUser(boolean block) {
        int row = tableUsers.getSelectedRow();
        if (row < 0) {
            UiUtil.showWarning(this, "Vui lòng chọn tài khoản trong bảng.", "Chưa chọn");
            return;
        }
        String studentId = String.valueOf(usersModel.getValueAt(row, 0));
        new SwingWorker<OperationResultDto, Void>() {
            @Override
            protected OperationResultDto doInBackground() throws Exception {
                return adminService.blockOrUnblockUser(authToken, studentId, block);
            }

            @Override
            protected void done() {
                try {
                    OperationResultDto res = get();
                    if (res.isSuccess()) {
                        UiUtil.showInfo(RemoteAdminFrame.this, res.getMessage(), "Thành công");
                        refreshUsers();
                        refreshClusterData();
                    } else {
                        UiUtil.showError(RemoteAdminFrame.this, res.getMessage(), "Thất bại");
                    }
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void sendAnnouncement() {
        if (adminService == null || authToken == null) return;
        String title = txtAnnTitle.getText().trim();
        String content = txtAnnContent.getText().trim();
        String sender = txtAnnSender.getText().trim();
        String level = String.valueOf(cbAnnLevel.getSelectedItem());
        if (title.isEmpty() || content.isEmpty()) {
            UiUtil.showWarning(this, "Nhập đầy đủ tiêu đề và nội dung thông báo.", "Thiếu thông tin");
            return;
        }
        AnnouncementDto dto = new AnnouncementDto(title, content, sender, level);
        new SwingWorker<OperationResultDto, Void>() {
            @Override
            protected OperationResultDto doInBackground() throws Exception {
                return adminService.broadcastAnnouncement(authToken, dto);
            }

            @Override
            protected void done() {
                try {
                    OperationResultDto res = get();
                    if (res.isSuccess()) {
                        UiUtil.showInfo(RemoteAdminFrame.this, res.getMessage(), "Thành công");
                        txtAnnTitle.setText("");
                        txtAnnContent.setText("");
                    } else {
                        UiUtil.showError(RemoteAdminFrame.this, res.getMessage(), "Thất bại");
                    }
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private void refreshLogs() {
        if (adminService == null || authToken == null) return;
        new SwingWorker<List<SessionLog>, Void>() {
            @Override
            protected List<SessionLog> doInBackground() throws Exception {
                return adminService.getRecentSessionLogs(authToken, 100);
            }

            @Override
            protected void done() {
                try {
                    logsModel.setRowCount(0);
                    for (SessionLog log : get()) {
                        logsModel.addRow(new Object[]{
                                log.getSessionId(),
                                log.getStudentId(),
                                log.getClientIp(),
                                log.getClientPort(),
                                log.getLoginTime() != null ? log.getLoginTime().format(TIME_FMT) : "",
                                log.getLogoutTime() != null ? log.getLogoutTime().format(TIME_FMT) : "",
                                log.getStatus()
                        });
                    }
                } catch (Exception e) {
                    UiUtil.showError(RemoteAdminFrame.this, e.getMessage(), "Lỗi RMI");
                }
            }
        }.execute();
    }

    private record ClusterSnapshot(List<ServerStatusDto> statuses, List<ClientSessionDto> sessions) {
    }

    private record CoursesSnapshot(List<Course> courses, boolean regOpen) {
    }
}
