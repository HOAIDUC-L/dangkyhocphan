package com.course.client.ui;

import com.course.client.config.ClientConfig;
import com.course.client.network.ClientSocketManager;
import com.course.client.network.ServerPushListener;
import com.course.client.service.ClientService;
import com.course.client.ui.util.UiUtil;
import com.course.common.dto.AnnouncementDto;
import com.course.common.dto.EnrollmentDetailDto;
import com.course.common.dto.LoginResponseDto;
import com.course.common.dto.RegistrationStatusDto;
import com.course.common.protocol.Response;

import javax.swing.*;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Modern University Portal Main Frame for authenticated students.
 * Includes live connection/node indicator, registration window badge, password change,
 * Light/Dark theme switcher, and automatic mid-session Failover reconnect.
 */
public class MainFrame extends JFrame implements ServerPushListener {
    private final LoginResponseDto currentUser;

    private final CoursePanel coursePanel;
    private final MyEnrollmentsPanel myEnrollmentsPanel;
    private final ScheduleMatrixPanel scheduleMatrixPanel;
    private final JTabbedPane tabbedPane;

    // Header dynamic indicators
    private JLabel lblConnectionStatus;
    private JLabel lblRegWindowBadge;

    // Credit progress bar components
    private JLabel lblCreditCount;
    private JLabel lblCreditHint;
    private JProgressBar progressBarCredits;

    // Announcement Banner components
    private JPanel bannerPanel;
    private JLabel lblBannerIcon;
    private JLabel lblBannerText;

    private final AtomicBoolean failoverInProgress = new AtomicBoolean(false);

    public MainFrame(LoginResponseDto user) {
        this.currentUser = user;

        setTitle("Cổng Đăng Ký Học Phần - " + (user != null ? user.getFullName() : "Sinh Viên")
                + " (" + (user != null ? user.getStudentId() : "") + ")");
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setSize(1200, 780);
        setMinimumSize(new Dimension(1040, 660));
        setLocationRelativeTo(null);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                handleWindowClose();
            }
        });

        JPanel contentPane = new JPanel(new BorderLayout(0, 0));
        setContentPane(contentPane);

        JPanel topContainer = new JPanel();
        topContainer.setLayout(new BoxLayout(topContainer, BoxLayout.Y_AXIS));

        topContainer.add(createHeaderBar());
        topContainer.add(createAnnouncementBanner());
        contentPane.add(topContainer, BorderLayout.NORTH);

        Runnable refreshCallback = this::syncEnrollmentsAndSchedule;

        this.coursePanel = new CoursePanel(refreshCallback);
        this.myEnrollmentsPanel = new MyEnrollmentsPanel(refreshCallback);
        this.scheduleMatrixPanel = new ScheduleMatrixPanel();

        tabbedPane = new JTabbedPane();
        tabbedPane.setFont(UiUtil.TITLE_FONT);
        tabbedPane.addTab("  Đăng Ký Học Phần  ", coursePanel);
        tabbedPane.addTab("  Học Phần Đã Đăng Ký  ", myEnrollmentsPanel);
        tabbedPane.addTab("  Thời Khóa Biểu Tuần  ", scheduleMatrixPanel);

        tabbedPane.addChangeListener(e -> {
            if (tabbedPane.getSelectedComponent() == scheduleMatrixPanel) {
                scheduleMatrixPanel.updateSchedule(myEnrollmentsPanel.getCurrentEnrollments());
            }
        });

        contentPane.add(tabbedPane, BorderLayout.CENTER);

        ClientSocketManager.getInstance().addPushListener(this);

        updateConnectionBadge(true);
        syncEnrollmentsAndSchedule();
        syncRegistrationStatus();
    }

    private JPanel createHeaderBar() {
        JPanel header = new JPanel(new BorderLayout(15, 10));
        header.setBorder(new CompoundBorder(
                new LineBorder(UiUtil.getBorderColor(), 1),
                new EmptyBorder(10, 16, 10, 16)
        ));

        // 1. Left Profile Card
        JPanel profileCard = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 0));
        profileCard.setOpaque(false);

        JLabel lblAvatar = new JLabel("🎓", SwingConstants.CENTER);
        lblAvatar.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 26));
        lblAvatar.setPreferredSize(new Dimension(44, 44));
        lblAvatar.setOpaque(true);
        lblAvatar.setBackground(new Color(238, 242, 255));
        lblAvatar.setForeground(UiUtil.COLOR_NAVY);
        lblAvatar.setBorder(new LineBorder(new Color(199, 210, 254), 1, true));
        profileCard.add(lblAvatar);

        JPanel infoPanel = new JPanel();
        infoPanel.setLayout(new BoxLayout(infoPanel, BoxLayout.Y_AXIS));
        infoPanel.setOpaque(false);

        JLabel lblName = new JLabel(currentUser != null ? currentUser.getFullName() : "Sinh viên");
        lblName.setFont(new Font(UiUtil.TITLE_FONT.getName(), Font.BOLD, 15));
        lblName.setForeground(UiUtil.getHeadingColor());

        String mssv = currentUser != null ? currentUser.getStudentId() : "N/A";
        String className = (currentUser != null && currentUser.getClassName() != null) ? currentUser.getClassName() : "N/A";
        JLabel lblDetails = new JLabel(String.format("MSSV: %s  •  Lớp: %s", mssv, className));
        lblDetails.setFont(UiUtil.SMALL_FONT);
        lblDetails.setForeground(Color.GRAY);

        lblConnectionStatus = new JLabel("• Trực tuyến");
        lblConnectionStatus.setFont(UiUtil.SMALL_FONT);
        lblConnectionStatus.setForeground(UiUtil.COLOR_SUCCESS_GREEN);

        JPanel subInfo = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        subInfo.setOpaque(false);
        subInfo.add(lblDetails);
        subInfo.add(lblConnectionStatus);

        infoPanel.add(lblName);
        infoPanel.add(Box.createVerticalStrut(2));
        infoPanel.add(subInfo);

        profileCard.add(infoPanel);
        header.add(profileCard, BorderLayout.WEST);

        // 2. Center: Credit Progress Card + Registration Window Badge
        JPanel creditCard = new JPanel();
        creditCard.setLayout(new BoxLayout(creditCard, BoxLayout.Y_AXIS));
        creditCard.setOpaque(false);
        creditCard.setBorder(new EmptyBorder(0, 10, 0, 10));

        JPanel creditTextRow = new JPanel(new BorderLayout(8, 0));
        creditTextRow.setOpaque(false);

        lblCreditCount = new JLabel("Số tín chỉ đã đăng ký: 0 / 24 TC (Tối thiểu: 12 TC)");
        lblCreditCount.setFont(UiUtil.TITLE_FONT);
        lblCreditCount.setForeground(UiUtil.getHeadingColor());
        creditTextRow.add(lblCreditCount, BorderLayout.WEST);

        lblCreditHint = new JLabel("Chưa đạt mức tối thiểu (12 TC)");
        lblCreditHint.setFont(UiUtil.SMALL_FONT);
        lblCreditHint.setForeground(UiUtil.COLOR_WARNING_AMBER);
        creditTextRow.add(lblCreditHint, BorderLayout.EAST);

        progressBarCredits = new JProgressBar(0, 24);
        progressBarCredits.setValue(0);
        progressBarCredits.setStringPainted(true);
        progressBarCredits.setString("0 / 24 TC");
        progressBarCredits.setFont(UiUtil.SMALL_FONT);
        progressBarCredits.setPreferredSize(new Dimension(280, 16));
        progressBarCredits.setForeground(UiUtil.COLOR_WARNING_AMBER);

        lblRegWindowBadge = new JLabel("Đợt ĐK: ĐANG MỞ");
        lblRegWindowBadge.setFont(UiUtil.SMALL_FONT);
        lblRegWindowBadge.setForeground(UiUtil.COLOR_SUCCESS_GREEN);

        JPanel bottomMetaRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        bottomMetaRow.setOpaque(false);
        bottomMetaRow.add(lblRegWindowBadge);

        creditCard.add(creditTextRow);
        creditCard.add(Box.createVerticalStrut(3));
        creditCard.add(progressBarCredits);
        creditCard.add(bottomMetaRow);

        header.add(creditCard, BorderLayout.CENTER);

        // 3. Right: Theme, Change Password, Logout
        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        actionPanel.setOpaque(false);

        JButton btnTheme = new JButton(UiUtil.isDarkMode() ? "Sáng" : "Tối");
        btnTheme.setFont(UiUtil.SMALL_FONT);
        btnTheme.setPreferredSize(new Dimension(70, 34));
        btnTheme.addActionListener(e -> {
            UiUtil.toggleTheme(this);
            btnTheme.setText(UiUtil.isDarkMode() ? "Sáng" : "Tối");
            lblName.setForeground(UiUtil.getHeadingColor());
            lblCreditCount.setForeground(UiUtil.getHeadingColor());
        });
        actionPanel.add(btnTheme);

        JButton btnChangePw = new JButton("Đổi mật khẩu");
        btnChangePw.setFont(UiUtil.SMALL_FONT);
        btnChangePw.setPreferredSize(new Dimension(112, 34));
        btnChangePw.addActionListener(e -> openChangePasswordDialog());
        actionPanel.add(btnChangePw);

        JButton btnLogout = new JButton("Đăng xuất");
        btnLogout.setFont(UiUtil.TITLE_FONT);
        btnLogout.setBackground(UiUtil.COLOR_DANGER_RED);
        btnLogout.setForeground(Color.WHITE);
        btnLogout.setPreferredSize(new Dimension(100, 34));
        btnLogout.addActionListener(e -> handleLogout());
        actionPanel.add(btnLogout);

        header.add(actionPanel, BorderLayout.EAST);
        return header;
    }

    private JPanel createAnnouncementBanner() {
        bannerPanel = new JPanel(new BorderLayout(12, 6));
        bannerPanel.setBorder(new CompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(251, 191, 36)),
                new EmptyBorder(8, 16, 8, 16)
        ));
        bannerPanel.setBackground(UiUtil.COLOR_WARNING_BG);
        bannerPanel.setVisible(false);

        lblBannerIcon = new JLabel("[INFO]");
        lblBannerIcon.setFont(UiUtil.TITLE_FONT);
        bannerPanel.add(lblBannerIcon, BorderLayout.WEST);

        lblBannerText = new JLabel("<html><b>[Ban Đào Tạo]</b> Thông báo khẩn cấp...</html>");
        lblBannerText.setFont(UiUtil.REGULAR_FONT);
        lblBannerText.setForeground(new Color(120, 53, 15));
        bannerPanel.add(lblBannerText, BorderLayout.CENTER);

        JButton btnDismiss = new JButton("✕");
        btnDismiss.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
        btnDismiss.setFocusPainted(false);
        btnDismiss.setBorderPainted(false);
        btnDismiss.setContentAreaFilled(false);
        btnDismiss.setForeground(new Color(120, 53, 15));
        btnDismiss.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnDismiss.setToolTipText("Đóng thông báo này");
        btnDismiss.addActionListener(e -> bannerPanel.setVisible(false));
        bannerPanel.add(btnDismiss, BorderLayout.EAST);

        return bannerPanel;
    }

    private void updateConnectionBadge(boolean connected) {
        SwingUtilities.invokeLater(() -> {
            if (connected) {
                String host = ClientSocketManager.getInstance().getConnectedHost();
                int port = ClientSocketManager.getInstance().getConnectedPort();
                String tlsTag = ClientConfig.getInstance().isTlsEnabled() ? " [TLS]" : "";
                String nodeHint = port == 9991 ? "Node 1" : (port == 9992 ? "Node 2" : "Port " + port);
                lblConnectionStatus.setText(String.format("• Trực tuyến (%s - %s:%d%s)",
                        nodeHint, host != null ? host : "127.0.0.1", port, tlsTag));
                lblConnectionStatus.setForeground(UiUtil.COLOR_SUCCESS_GREEN);
            } else {
                lblConnectionStatus.setText("• Mất kết nối");
                lblConnectionStatus.setForeground(UiUtil.COLOR_DANGER_RED);
            }
        });
    }

    private void updateRegistrationWindowBadge(boolean open) {
        SwingUtilities.invokeLater(() -> {
            if (open) {
                lblRegWindowBadge.setText("Đợt ĐK: ĐANG MỞ");
                lblRegWindowBadge.setForeground(UiUtil.COLOR_SUCCESS_GREEN);
            } else {
                lblRegWindowBadge.setText("Đợt ĐK: ĐÃ ĐÓNG (Chỉ xem)");
                lblRegWindowBadge.setForeground(UiUtil.COLOR_DANGER_RED);
            }
        });
    }

    private void syncRegistrationStatus() {
        SwingWorker<RegistrationStatusDto, Void> worker = new SwingWorker<>() {
            @Override
            protected RegistrationStatusDto doInBackground() {
                return ClientService.getInstance().getRegistrationStatus();
            }

            @Override
            protected void done() {
                try {
                    RegistrationStatusDto dto = get();
                    if (dto != null) {
                        updateRegistrationWindowBadge(dto.isOpen());
                    }
                } catch (Exception ignored) {
                }
            }
        };
        worker.execute();
    }

    private void openChangePasswordDialog() {
        JDialog dialog = new JDialog(this, "Đổi Mật Khẩu Tài Khoản", true);
        dialog.setSize(400, 260);
        dialog.setLocationRelativeTo(this);
        dialog.setLayout(new BorderLayout(10, 10));

        JPanel form = new JPanel(new GridLayout(3, 2, 10, 10));
        form.setBorder(new EmptyBorder(16, 18, 10, 18));

        JPasswordField txtOld = new JPasswordField();
        JPasswordField txtNew = new JPasswordField();
        JPasswordField txtConfirm = new JPasswordField();

        form.add(new JLabel("Mật khẩu hiện tại:"));
        form.add(txtOld);
        form.add(new JLabel("Mật khẩu mới (>= 6 ký tự):"));
        form.add(txtNew);
        form.add(new JLabel("Nhập lại mật khẩu mới:"));
        form.add(txtConfirm);
        dialog.add(form, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 10));
        JButton btnCancel = new JButton("Hủy");
        btnCancel.addActionListener(e -> dialog.dispose());
        JButton btnSave = new JButton("Lưu mật khẩu");
        btnSave.setBackground(UiUtil.PRIMARY_COLOR);
        btnSave.setForeground(Color.WHITE);
        btnSave.addActionListener(e -> {
            String oldPw = new String(txtOld.getPassword());
            String newPw = new String(txtNew.getPassword());
            String confPw = new String(txtConfirm.getPassword());
            if (oldPw.isEmpty() || newPw.length() < 6) {
                UiUtil.showWarning(dialog, "Mật khẩu mới phải có ít nhất 6 ký tự.", "Thiếu thông tin");
                return;
            }
            if (!newPw.equals(confPw)) {
                UiUtil.showWarning(dialog, "Mật khẩu xác nhận không khớp.", "Lỗi");
                return;
            }
            btnSave.setEnabled(false);
            new SwingWorker<Response, Void>() {
                @Override
                protected Response doInBackground() {
                    return ClientService.getInstance().changePassword(oldPw, newPw);
                }

                @Override
                protected void done() {
                    btnSave.setEnabled(true);
                    try {
                        Response res = get();
                        if (res.isSuccess()) {
                            UiUtil.showInfo(dialog, res.getMessage(), "Thành công");
                            dialog.dispose();
                        } else {
                            UiUtil.showError(dialog, res.getMessage(), "Không thành công");
                        }
                    } catch (Exception ex) {
                        UiUtil.showError(dialog, "Lỗi: " + ex.getMessage(), "Lỗi");
                    }
                }
            }.execute();
        });
        actions.add(btnCancel);
        actions.add(btnSave);
        dialog.add(actions, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }

    public void updateCreditProgress(int totalCredits) {
        SwingUtilities.invokeLater(() -> {
            progressBarCredits.setValue(Math.min(24, totalCredits));
            progressBarCredits.setString(totalCredits + " / 24 TC");
            lblCreditCount.setText(String.format("Số tín chỉ đã đăng ký: %d / 24 TC (Tối thiểu: 12 TC)", totalCredits));

            if (totalCredits < 12) {
                progressBarCredits.setForeground(UiUtil.COLOR_WARNING_AMBER);
                lblCreditHint.setText("Chưa đủ số tín chỉ tối thiểu (12 TC)");
                lblCreditHint.setForeground(UiUtil.COLOR_WARNING_AMBER);
            } else if (totalCredits <= 24) {
                progressBarCredits.setForeground(UiUtil.COLOR_SUCCESS_GREEN);
                lblCreditHint.setText("Số tín chỉ hợp lệ (Đủ điều kiện)");
                lblCreditHint.setForeground(UiUtil.COLOR_SUCCESS_GREEN);
            } else {
                progressBarCredits.setForeground(UiUtil.COLOR_DANGER_RED);
                lblCreditHint.setText("Vượt quá giới hạn tối đa 24 TC");
                lblCreditHint.setForeground(UiUtil.COLOR_DANGER_RED);
            }
        });
    }

    private void syncEnrollmentsAndSchedule() {
        SwingWorker<List<EnrollmentDetailDto>, Void> worker = new SwingWorker<>() {
            @Override
            protected List<EnrollmentDetailDto> doInBackground() {
                return ClientService.getInstance().getMyEnrollments();
            }

            @Override
            protected void done() {
                try {
                    List<EnrollmentDetailDto> list = get();
                    myEnrollmentsPanel.updateTableData(list);
                    scheduleMatrixPanel.updateSchedule(list);
                    coursePanel.setStudentEnrollments(list);

                    int totalCredits = (list != null) ?
                            list.stream().mapToInt(EnrollmentDetailDto::getCredits).sum() : 0;
                    updateCreditProgress(totalCredits);
                } catch (Exception ignored) {
                }
            }
        };
        worker.execute();
    }

    private void cleanupListeners() {
        ClientSocketManager.getInstance().removePushListener(this);
        if (coursePanel != null) {
            ClientSocketManager.getInstance().removePushListener(coursePanel);
        }
    }

    private void handleLogout() {
        int confirm = JOptionPane.showConfirmDialog(this,
                "Bạn có chắc chắn muốn đăng xuất khỏi hệ thống?",
                "Xác nhận đăng xuất", JOptionPane.YES_NO_OPTION);

        if (confirm == JOptionPane.YES_OPTION) {
            cleanupListeners();
            new Thread(() -> {
                try {
                    ClientService.getInstance().logout();
                } catch (Exception ignored) {
                } finally {
                    SwingUtilities.invokeLater(this::returnToLoginFrame);
                }
            }, "Client-LogoutThread").start();
        }
    }

    private void handleWindowClose() {
        int confirm = JOptionPane.showConfirmDialog(this,
                "Bạn có chắc chắn muốn thoát khỏi ứng dụng?",
                "Xác nhận thoát", JOptionPane.YES_NO_OPTION);

        if (confirm == JOptionPane.YES_OPTION) {
            cleanupListeners();
            new Thread(() -> {
                try {
                    ClientService.getInstance().logout();
                } catch (Exception ignored) {
                } finally {
                    System.exit(0);
                }
            }, "Client-ExitThread").start();
        }
    }

    private void returnToLoginFrame() {
        LoginFrame loginFrame = new LoginFrame();
        loginFrame.setVisible(true);
        dispose();
    }

    @Override
    public void onConnected() {
        updateConnectionBadge(true);
    }

    @Override
    public void onCourseUpdated(String courseId, int remainingSlots) {
    }

    @Override
    public void onRegistrationStatusChanged(boolean open, String message) {
        updateRegistrationWindowBadge(open);
        onAnnouncement(new AnnouncementDto(
                open ? "Mở đợt đăng ký học phần" : "Đóng đợt đăng ký học phần",
                message != null ? message : "",
                "Ban Đào Tạo",
                open ? "INFO" : "WARNING"
        ));
    }

    @Override
    public void onAnnouncement(AnnouncementDto announcement) {
        if (announcement == null) {
            return;
        }

        SwingUtilities.invokeLater(() -> {
            String level = announcement.getLevel() != null ? announcement.getLevel().toUpperCase() : "INFO";
            String sender = announcement.getSender() != null ? announcement.getSender() : "Ban Đào Tạo";
            String title = announcement.getTitle() != null ? announcement.getTitle() : "";
            String content = announcement.getContent() != null ? announcement.getContent() : "";
            String time = announcement.getTimestamp() != null ? announcement.getTimestamp() : "";

            if ("URGENT".equals(level)) {
                bannerPanel.setBackground(new Color(254, 226, 226));
                bannerPanel.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(239, 68, 68)));
                lblBannerIcon.setText("[KHẨN CẤP]");
                lblBannerIcon.setForeground(new Color(153, 27, 27));
                lblBannerText.setForeground(new Color(153, 27, 27));
            } else if ("WARNING".equals(level)) {
                bannerPanel.setBackground(UiUtil.COLOR_WARNING_BG);
                bannerPanel.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(245, 158, 11)));
                lblBannerIcon.setText("[CẢNH BÁO]");
                lblBannerIcon.setForeground(new Color(146, 64, 14));
                lblBannerText.setForeground(new Color(146, 64, 14));
            } else {
                bannerPanel.setBackground(new Color(224, 242, 254));
                bannerPanel.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(56, 189, 248)));
                lblBannerIcon.setText("[THÔNG BÁO]");
                lblBannerIcon.setForeground(new Color(3, 105, 161));
                lblBannerText.setForeground(new Color(3, 105, 161));
            }

            String htmlText = String.format(
                    "<html><b>[%s - %s] %s</b>: %s <small style='color:#6B7280;'>(%s)</small></html>",
                    level, sender, title, content, time
            );
            lblBannerText.setText(htmlText);
            bannerPanel.setVisible(true);
            bannerPanel.revalidate();
            bannerPanel.repaint();

            if ("URGENT".equals(level)) {
                JOptionPane.showMessageDialog(this,
                        String.format("THÔNG BÁO KHẨN CẤP TỪ %s:\n\n%s\n\n%s", sender.toUpperCase(), title, content),
                        "THÔNG BÁO KHẨN CẤP",
                        JOptionPane.WARNING_MESSAGE);
            }
        });
    }

    @Override
    public void onForceLogout(String message) {
        SwingUtilities.invokeLater(() -> {
            cleanupListeners();
            JOptionPane.showMessageDialog(this,
                    message,
                    "Thông báo từ Quản Trị Viên",
                    JOptionPane.WARNING_MESSAGE);
            returnToLoginFrame();
        });
    }

    @Override
    public void onDisconnected(String reason) {
        updateConnectionBadge(false);
        ClientConfig config = ClientConfig.getInstance();
        int currentPort = ClientSocketManager.getInstance().getConnectedPort();
        int backupPort = currentPort == 9991 ? 9992 : (currentPort == 9992 ? 9991 : -1);

        // Live mid-session Auto Failover if enabled and a backup cluster node exists
        if (config.isAutoFailoverMode() && backupPort > 0 && failoverInProgress.compareAndSet(false, true)) {
            SwingUtilities.invokeLater(() -> {
                lblConnectionStatus.setText("• Đang chuyển vùng sang cổng " + backupPort + "...");
                lblConnectionStatus.setForeground(UiUtil.COLOR_WARNING_AMBER);
            });

            SwingWorker<Boolean, Void> failoverWorker = new SwingWorker<>() {
                @Override
                protected Boolean doInBackground() {
                    return ClientService.getInstance().attemptFailoverReconnect(config.getServerHost(), backupPort);
                }

                @Override
                protected void done() {
                    failoverInProgress.set(false);
                    try {
                        if (Boolean.TRUE.equals(get())) {
                            updateConnectionBadge(true);
                            coursePanel.loadCourses();
                            syncEnrollmentsAndSchedule();
                            syncRegistrationStatus();
                            onAnnouncement(new AnnouncementDto(
                                    "Tự động chuyển vùng thành công",
                                    "Kết nối đã được khôi phục sang Server dự phòng (cổng " + backupPort + ").",
                                    "Hệ Thống Cluster",
                                    "INFO"
                            ));
                            return;
                        }
                    } catch (Exception ignored) {
                    }
                    promptReturnToLogin(reason);
                }
            };
            failoverWorker.execute();
            return;
        }

        promptReturnToLogin(reason);
    }

    private void promptReturnToLogin(String reason) {
        SwingUtilities.invokeLater(() -> {
            int option = JOptionPane.showConfirmDialog(this,
                    "Mất kết nối với máy chủ: " + reason + "\nBạn có muốn trở về màn hình đăng nhập không?",
                    "Mất kết nối", JOptionPane.YES_NO_OPTION, JOptionPane.ERROR_MESSAGE);
            if (option == JOptionPane.YES_OPTION) {
                cleanupListeners();
                returnToLoginFrame();
            }
        });
    }
}
