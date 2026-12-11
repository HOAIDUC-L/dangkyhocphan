package com.course.client.ui;

import com.course.client.config.ClientConfig;
import com.course.client.service.ClientService;
import com.course.client.ui.util.UiUtil;
import com.course.common.dto.LoginResponseDto;
import com.course.common.protocol.Response;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;

/**
 * Swing login frame for student authentication with editable Server Host/IP,
 * cluster node selection, Auto Failover, optional TLS, and Remote Admin (RMI) shortcut.
 */
public class LoginFrame extends JFrame {
    private final JTextField txtServerHost;
    private final JTextField txtUsername;
    private final JPasswordField txtPassword;
    private final JComboBox<String> cmbServerNode;
    private final JCheckBox chkTls;
    private final JButton btnLogin;
    private final JButton btnRemoteAdmin;
    private final JLabel lblStatus;

    public LoginFrame() {
        UiUtil.setupLookAndFeel();

        setTitle("Hệ Thống Đăng Ký Học Phần - Client");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(480, 560);
        setLocationRelativeTo(null);
        setResizable(false);

        JPanel mainPanel = new JPanel(new BorderLayout(12, 12));
        mainPanel.setBorder(new EmptyBorder(20, 28, 20, 28));

        // Header
        JPanel headerPanel = new JPanel(new BorderLayout(4, 4));
        headerPanel.setOpaque(false);

        JPanel titleBox = new JPanel(new GridLayout(2, 1, 4, 4));
        titleBox.setOpaque(false);
        JLabel lblTitle = new JLabel("ĐĂNG NHẬP HỆ THỐNG", SwingConstants.CENTER);
        lblTitle.setFont(UiUtil.HEADER_FONT);
        lblTitle.setForeground(UiUtil.getHeadingColor());

        JLabel lblSubtitle = new JLabel("Cổng thông tin Đăng ký học phần (TCP / TLS)", SwingConstants.CENTER);
        lblSubtitle.setFont(UiUtil.REGULAR_FONT);
        lblSubtitle.setForeground(Color.GRAY);

        titleBox.add(lblTitle);
        titleBox.add(lblSubtitle);
        headerPanel.add(titleBox, BorderLayout.CENTER);

        JButton btnTheme = new JButton(UiUtil.isDarkMode() ? "Sáng" : "Tối");
        btnTheme.setFont(UiUtil.SMALL_FONT);
        btnTheme.setToolTipText("Chuyển giao diện Sáng / Tối");
        btnTheme.setFocusPainted(false);
        btnTheme.setPreferredSize(new Dimension(56, 30));
        btnTheme.addActionListener(e -> {
            UiUtil.toggleTheme(this);
            btnTheme.setText(UiUtil.isDarkMode() ? "Sáng" : "Tối");
            lblTitle.setForeground(UiUtil.getHeadingColor());
        });
        headerPanel.add(btnTheme, BorderLayout.EAST);
        mainPanel.add(headerPanel, BorderLayout.NORTH);

        // Form fields
        JPanel formPanel = new JPanel(new GridBagLayout());
        formPanel.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(5, 0, 5, 0);
        gbc.weightx = 1.0;

        gbc.gridx = 0;
        gbc.gridy = 0;
        JLabel lblHost = new JLabel("Địa chỉ Server (Host / IP):");
        lblHost.setFont(UiUtil.TITLE_FONT);
        formPanel.add(lblHost, gbc);

        gbc.gridy = 1;
        txtServerHost = new JTextField(ClientConfig.getInstance().getServerHost(), 20);
        txtServerHost.setFont(UiUtil.REGULAR_FONT);
        txtServerHost.setPreferredSize(new Dimension(300, 34));
        txtServerHost.putClientProperty("JTextField.placeholderText", "VD: 127.0.0.1 hoặc 192.168.1.15");
        formPanel.add(txtServerHost, gbc);

        gbc.gridy = 2;
        JLabel lblUser = new JLabel("Tên đăng nhập / MSSV:");
        lblUser.setFont(UiUtil.TITLE_FONT);
        formPanel.add(lblUser, gbc);

        gbc.gridy = 3;
        txtUsername = new JTextField(20);
        txtUsername.setFont(UiUtil.REGULAR_FONT);
        txtUsername.setPreferredSize(new Dimension(300, 34));
        txtUsername.putClientProperty("JTextField.placeholderText", "Nhập tên đăng nhập (VD: sv01)");
        formPanel.add(txtUsername, gbc);

        gbc.gridy = 4;
        JLabel lblPass = new JLabel("Mật khẩu:");
        lblPass.setFont(UiUtil.TITLE_FONT);
        formPanel.add(lblPass, gbc);

        gbc.gridy = 5;
        txtPassword = new JPasswordField(20);
        txtPassword.setFont(UiUtil.REGULAR_FONT);
        txtPassword.setPreferredSize(new Dimension(300, 34));
        txtPassword.putClientProperty("JTextField.placeholderText", "Nhập mật khẩu");
        formPanel.add(txtPassword, gbc);

        gbc.gridy = 6;
        JLabel lblServerNode = new JLabel("Cụm Máy Chủ (Server Cluster):");
        lblServerNode.setFont(UiUtil.TITLE_FONT);
        formPanel.add(lblServerNode, gbc);

        gbc.gridy = 7;
        String[] serverOptions = {
                "Server Node 1 (Cổng 9991)",
                "Server Node 2 (Cổng 9992)",
                "Tự động (Auto Failover: 9991 -> 9992)",
                "Mặc định (Cổng 9999)"
        };
        cmbServerNode = new JComboBox<>(serverOptions);
        cmbServerNode.setFont(UiUtil.REGULAR_FONT);
        cmbServerNode.setPreferredSize(new Dimension(300, 34));
        cmbServerNode.setSelectedIndex(ClientConfig.getInstance().getLastNodeIndex());
        formPanel.add(cmbServerNode, gbc);

        gbc.gridy = 8;
        JPanel optionRow = new JPanel(new BorderLayout());
        optionRow.setOpaque(false);
        chkTls = new JCheckBox("Mã hóa TLS/SSL Socket");
        chkTls.setFont(UiUtil.SMALL_FONT);
        chkTls.setSelected(ClientConfig.getInstance().isTlsEnabled());
        optionRow.add(chkTls, BorderLayout.WEST);

        JLabel lblHint = new JLabel("TK mẫu: sv01 / 123456");
        lblHint.setFont(UiUtil.SMALL_FONT);
        lblHint.setForeground(Color.GRAY);
        optionRow.add(lblHint, BorderLayout.EAST);
        formPanel.add(optionRow, gbc);

        mainPanel.add(formPanel, BorderLayout.CENTER);

        // Footer & Actions
        JPanel footerPanel = new JPanel(new BorderLayout(8, 8));
        footerPanel.setOpaque(false);

        JPanel btnGroup = new JPanel(new GridLayout(2, 1, 6, 8));
        btnGroup.setOpaque(false);

        btnLogin = new JButton("ĐĂNG NHẬP");
        btnLogin.setFont(UiUtil.TITLE_FONT);
        btnLogin.setBackground(UiUtil.PRIMARY_COLOR);
        btnLogin.setForeground(Color.WHITE);
        btnLogin.setFocusPainted(false);
        btnLogin.setPreferredSize(new Dimension(300, 40));
        btnLogin.addActionListener(this::handleLogin);
        btnGroup.add(btnLogin);

        btnRemoteAdmin = new JButton("Quản Trị Từ Xa (Java RMI)");
        btnRemoteAdmin.setFont(UiUtil.REGULAR_FONT);
        btnRemoteAdmin.setFocusPainted(false);
        btnRemoteAdmin.setPreferredSize(new Dimension(300, 34));
        btnRemoteAdmin.addActionListener(e -> openRemoteAdmin());
        btnGroup.add(btnRemoteAdmin);

        footerPanel.add(btnGroup, BorderLayout.NORTH);

        lblStatus = new JLabel("Sẵn sàng kết nối tới máy chủ", SwingConstants.CENTER);
        lblStatus.setFont(UiUtil.SMALL_FONT);
        lblStatus.setForeground(Color.GRAY);
        footerPanel.add(lblStatus, BorderLayout.SOUTH);

        mainPanel.add(footerPanel, BorderLayout.SOUTH);

        setContentPane(mainPanel);
        getRootPane().setDefaultButton(btnLogin);
    }

    private void openRemoteAdmin() {
        String host = txtServerHost.getText().trim();
        if (host.isEmpty()) {
            host = ClientConfig.getInstance().getServerHost();
        }
        RemoteAdminFrame adminFrame = new RemoteAdminFrame(host, ClientConfig.getInstance().getRmiPort());
        adminFrame.setVisible(true);
    }

    private void handleLogin(ActionEvent event) {
        String host = txtServerHost.getText().trim();
        String username = txtUsername.getText().trim();
        String password = new String(txtPassword.getPassword());
        int serverOptionIndex = cmbServerNode.getSelectedIndex();
        boolean useTls = chkTls.isSelected();

        if (host.isEmpty()) {
            UiUtil.showWarning(this, "Vui lòng nhập địa chỉ IP / Hostname của Server.", "Thiếu thông tin");
            return;
        }
        if (username.isEmpty() || password.isEmpty()) {
            UiUtil.showWarning(this, "Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu.", "Thiếu thông tin");
            return;
        }

        btnLogin.setEnabled(false);
        lblStatus.setText("Đang kết nối và xác thực với máy chủ...");
        lblStatus.setForeground(UiUtil.COLOR_ACCENT);

        SwingWorker<Response, String> worker = new SwingWorker<>() {
            @Override
            protected Response doInBackground() {
                ClientConfig config = ClientConfig.getInstance();
                config.setServerHost(host);
                config.setTlsEnabled(useTls);
                config.setLastNodeIndex(serverOptionIndex);

                if (serverOptionIndex == 0) {
                    config.setAutoFailoverMode(false);
                    config.setServerPort(9991);
                    return ClientService.getInstance().login(username, password);
                } else if (serverOptionIndex == 1) {
                    config.setAutoFailoverMode(false);
                    config.setServerPort(9992);
                    return ClientService.getInstance().login(username, password);
                } else if (serverOptionIndex == 3) {
                    config.setAutoFailoverMode(false);
                    config.setServerPort(9999);
                    return ClientService.getInstance().login(username, password);
                } else {
                    config.setAutoFailoverMode(true);
                    publish("Đang thử kết nối Server Node 1 (Cổng 9991)...");
                    config.setServerPort(9991);
                    Response resp = ClientService.getInstance().login(username, password);

                    if (!resp.isSuccess() && isConnectionFailure(resp)) {
                        publish("Node 1 không phản hồi. Tự động chuyển vùng sang Node 2 (Cổng 9992)...");
                        config.setServerPort(9992);
                        resp = ClientService.getInstance().login(username, password);
                    }
                    return resp;
                }
            }

            private boolean isConnectionFailure(Response resp) {
                if (resp == null) return true;
                String msg = resp.getMessage();
                return msg != null && (msg.contains("Không thể kết nối") || msg.contains("Connection refused") ||
                        msg.contains("timed out") || msg.contains("refused") || msg.contains("Lỗi kết nối"));
            }

            @Override
            protected void process(java.util.List<String> chunks) {
                if (!chunks.isEmpty()) {
                    lblStatus.setText(chunks.get(chunks.size() - 1));
                    lblStatus.setForeground(UiUtil.COLOR_ACCENT);
                }
            }

            @Override
            protected void done() {
                btnLogin.setEnabled(true);
                try {
                    Response response = get();
                    if (response.isSuccess()) {
                        lblStatus.setText("Đăng nhập thành công! Đang chuyển hướng...");
                        lblStatus.setForeground(UiUtil.SUCCESS_COLOR);

                        LoginResponseDto user = response.getDataAs(LoginResponseDto.class);
                        openMainDashboard(user);
                    } else {
                        lblStatus.setText("Đăng nhập thất bại: " + response.getMessage());
                        lblStatus.setForeground(UiUtil.DANGER_COLOR);
                        UiUtil.showError(LoginFrame.this, response.getMessage(), "Đăng nhập thất bại");
                    }
                } catch (Exception e) {
                    lblStatus.setText("Lỗi kết nối máy chủ");
                    lblStatus.setForeground(UiUtil.DANGER_COLOR);
                    UiUtil.showError(LoginFrame.this, "Không thể kết nối đến máy chủ: " + e.getMessage(), "Lỗi mạng");
                }
            }
        };
        worker.execute();
    }

    private void openMainDashboard(LoginResponseDto user) {
        SwingUtilities.invokeLater(() -> {
            MainFrame mainFrame = new MainFrame(user);
            mainFrame.setVisible(true);
            dispose();
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            LoginFrame frame = new LoginFrame();
            frame.setVisible(true);
        });
    }
}
