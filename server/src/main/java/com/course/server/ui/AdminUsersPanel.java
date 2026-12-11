package com.course.server.ui;

import com.course.common.dto.BlockUserRequestDto;
import com.course.common.model.User;
import com.course.common.protocol.Response;
import com.course.server.ServerContext;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Admin Dashboard tab for searching users and blocking/unblocking accounts.
 */
class AdminUsersPanel extends JPanel {
    private final DefaultTableModel model;
    private final JTable table;
    private final JTextField txtFilter;
    private final JTextField txtAccountIdentifier;
    private final List<User> cachedUsers = new ArrayList<>();
    private final Runnable onUsersChanged;

    AdminUsersPanel(Runnable onUsersChanged) {
        this.onUsersChanged = onUsersChanged;
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));

        JPanel topBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        topBar.add(new JLabel("Tìm tài khoản:"));
        txtFilter = new JTextField(20);
        txtFilter.putClientProperty("JTextField.placeholderText", "MSSV, username, họ tên...");
        txtFilter.addActionListener(e -> renderTable());
        topBar.add(txtFilter);

        JButton btnFilter = new JButton("Lọc");
        btnFilter.addActionListener(e -> renderTable());
        topBar.add(btnFilter);

        JButton btnRefresh = new JButton("Tải Lại Danh Sách");
        btnRefresh.addActionListener(e -> refresh());
        topBar.add(btnRefresh);
        add(topBar, BorderLayout.NORTH);

        String[] cols = {"MSSV / ID", "Username", "Họ Tên", "Email", "Lớp", "Quyền", "Trạng Thái"};
        model = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        table = new JTable(model);
        table.setRowHeight(26);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        txtAccountIdentifier = new JTextField(15);
        table.getSelectionModel().addListSelectionListener(e -> {
            int row = table.getSelectedRow();
            if (row >= 0) {
                txtAccountIdentifier.setText(String.valueOf(model.getValueAt(row, 0)));
            }
        });
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel bottomBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 4));
        bottomBar.add(new JLabel("MSSV / Email / Username:"));
        bottomBar.add(txtAccountIdentifier);

        JButton btnBlock = new JButton("KHÓA TÀI KHOẢN (BLOCK)");
        btnBlock.setBackground(new Color(217, 119, 6));
        btnBlock.setForeground(Color.WHITE);
        btnBlock.addActionListener(e -> handleBlock(true));
        bottomBar.add(btnBlock);

        JButton btnUnblock = new JButton("MỞ KHÓA TÀI KHOẢN (UNBLOCK)");
        btnUnblock.setBackground(new Color(16, 185, 129));
        btnUnblock.setForeground(Color.WHITE);
        btnUnblock.addActionListener(e -> handleBlock(false));
        bottomBar.add(btnUnblock);

        add(bottomBar, BorderLayout.SOUTH);
    }

    void refresh() {
        new SwingWorker<List<User>, Void>() {
            @Override
            protected List<User> doInBackground() {
                return ServerContext.getInstance().getAdminService().getAllUsersList();
            }

            @Override
            protected void done() {
                try {
                    cachedUsers.clear();
                    cachedUsers.addAll(get());
                    renderTable();
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(AdminUsersPanel.this, "Lỗi tải danh sách tài khoản: " + e.getMessage(),
                            "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void renderTable() {
        String q = txtFilter.getText().trim().toLowerCase();
        model.setRowCount(0);
        for (User u : cachedUsers) {
            if (!q.isEmpty()) {
                boolean match = u.getStudentId().toLowerCase().contains(q)
                        || u.getUsername().toLowerCase().contains(q)
                        || u.getFullName().toLowerCase().contains(q)
                        || (u.getEmail() != null && u.getEmail().toLowerCase().contains(q));
                if (!match) continue;
            }
            model.addRow(new Object[]{
                    u.getStudentId(), u.getUsername(), u.getFullName(), u.getEmail(),
                    u.getClassName(), u.getRole(), u.isActive() ? "HOẠT ĐỘNG" : "BỊ KHÓA"
            });
        }
    }

    private void handleBlock(boolean block) {
        String identifier = txtAccountIdentifier.getText().trim();
        if (identifier.isEmpty()) {
            int row = table.getSelectedRow();
            if (row >= 0) {
                identifier = String.valueOf(model.getValueAt(row, 0));
            }
        }
        if (identifier.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn tài khoản hoặc nhập MSSV/Username/Email.",
                    "Thiếu thông tin", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String actionName = block ? "KHÓA" : "MỞ KHÓA";
        int confirm = JOptionPane.showConfirmDialog(this,
                String.format("Bạn có chắc chắn muốn %s tài khoản '%s' không?", actionName, identifier),
                "Xác nhận " + actionName, JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        final BlockUserRequestDto dto = new BlockUserRequestDto(identifier, block);
        new SwingWorker<Response, Void>() {
            @Override
            protected Response doInBackground() {
                return ServerContext.getInstance().getAdminService().blockUser(dto, null);
            }

            @Override
            protected void done() {
                try {
                    Response res = get();
                    if (res.isSuccess()) {
                        JOptionPane.showMessageDialog(AdminUsersPanel.this, res.getMessage(), "Thành công", JOptionPane.INFORMATION_MESSAGE);
                        txtAccountIdentifier.setText("");
                        refresh();
                        if (onUsersChanged != null) {
                            onUsersChanged.run();
                        }
                    } else {
                        JOptionPane.showMessageDialog(AdminUsersPanel.this, res.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(AdminUsersPanel.this, e.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}
