package com.course.server.ui;

import com.course.common.constants.AppConstants;
import com.course.common.dto.OperationResultDto;
import com.course.common.model.Course;
import com.course.common.model.User;
import com.course.server.ServerContext;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Admin Dashboard tab for Course CRUD, occupancy monitoring, and enrolled student inspection.
 */
class AdminCoursesPanel extends JPanel {
    private final DefaultTableModel model;
    private final JTable table;
    private final List<Course> cachedCourses = new ArrayList<>();

    AdminCoursesPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));

        String[] cols = {"Mã lớp HP", "Mã môn", "Tên học phần", "TC", "Giảng viên", "Thứ", "Tiết", "Phòng", "Đã ĐK / Tổng", "Còn lại"};
        model = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
        table = new JTable(model);
        table.setRowHeight(26);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        JButton btnRefresh = new JButton("Làm Mới");
        btnRefresh.addActionListener(e -> refresh());
        toolbar.add(btnRefresh);

        JButton btnStudents = new JButton("Xem DS Sinh Viên");
        btnStudents.addActionListener(e -> viewStudents());
        toolbar.add(btnStudents);

        JButton btnAdd = new JButton("+ Thêm Lớp HP");
        btnAdd.setBackground(new Color(37, 99, 235));
        btnAdd.setForeground(Color.WHITE);
        btnAdd.addActionListener(e -> openCourseDialog(null));
        toolbar.add(btnAdd);

        JButton btnEdit = new JButton("Sửa Lớp HP");
        btnEdit.addActionListener(e -> {
            int row = table.getSelectedRow();
            if (row < 0 || row >= cachedCourses.size()) {
                JOptionPane.showMessageDialog(this, "Vui lòng chọn lớp học phần cần sửa.", "Chưa chọn", JOptionPane.WARNING_MESSAGE);
                return;
            }
            openCourseDialog(cachedCourses.get(row));
        });
        toolbar.add(btnEdit);

        JButton btnDelete = new JButton("Xóa Lớp HP");
        btnDelete.setBackground(new Color(239, 68, 68));
        btnDelete.setForeground(Color.WHITE);
        btnDelete.addActionListener(e -> deleteSelected());
        toolbar.add(btnDelete);

        add(toolbar, BorderLayout.SOUTH);
    }

    void refresh() {
        new SwingWorker<List<Course>, Void>() {
            @Override
            protected List<Course> doInBackground() {
                return ServerContext.getInstance().getAdminService().getAllCoursesList();
            }

            @Override
            protected void done() {
                try {
                    List<Course> list = get();
                    cachedCourses.clear();
                    cachedCourses.addAll(list);
                    model.setRowCount(0);
                    for (Course c : list) {
                        int enrolled = c.getMaxSlots() - c.getRemainingSlots();
                        model.addRow(new Object[]{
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
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(AdminCoursesPanel.this, "Lỗi tải học phần: " + e.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void openCourseDialog(Course existing) {
        boolean isEdit = existing != null;
        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new JDialog(owner, isEdit ? "Cập Nhật Lớp Học Phần" : "Thêm Lớp Học Phần Mới", Dialog.ModalityType.APPLICATION_MODAL);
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
        btnSave.setBackground(new Color(15, 43, 92));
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
                protected OperationResultDto doInBackground() {
                    return isEdit
                            ? ServerContext.getInstance().getAdminService().updateCourseResult(c)
                            : ServerContext.getInstance().getAdminService().createCourseResult(c);
                }

                @Override
                protected void done() {
                    try {
                        OperationResultDto res = get();
                        if (res.isSuccess()) {
                            JOptionPane.showMessageDialog(dialog, res.getMessage(), "Thành công", JOptionPane.INFORMATION_MESSAGE);
                            dialog.dispose();
                            refresh();
                        } else {
                            JOptionPane.showMessageDialog(dialog, res.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                        }
                    } catch (Exception ex) {
                        JOptionPane.showMessageDialog(dialog, ex.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                    }
                }
            }.execute();
        });
        actions.add(btnCancel);
        actions.add(btnSave);
        dialog.add(actions, BorderLayout.SOUTH);
        dialog.setVisible(true);
    }

    private void deleteSelected() {
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Vui lòng chọn lớp học phần cần xóa.", "Chưa chọn", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String courseId = String.valueOf(model.getValueAt(row, 0));
        int confirm = JOptionPane.showConfirmDialog(this, "Xóa lớp học phần " + courseId + "?",
                "Xác nhận xóa", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        new SwingWorker<OperationResultDto, Void>() {
            @Override
            protected OperationResultDto doInBackground() {
                return ServerContext.getInstance().getAdminService().deleteCourseResult(courseId);
            }

            @Override
            protected void done() {
                try {
                    OperationResultDto res = get();
                    if (res.isSuccess()) {
                        JOptionPane.showMessageDialog(AdminCoursesPanel.this, res.getMessage(), "Thành công", JOptionPane.INFORMATION_MESSAGE);
                        refresh();
                    } else {
                        JOptionPane.showMessageDialog(AdminCoursesPanel.this, res.getMessage(), "Không thể xóa", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(AdminCoursesPanel.this, e.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void viewStudents() {
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Chọn một lớp học phần để xem danh sách sinh viên.", "Chưa chọn", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String courseId = String.valueOf(model.getValueAt(row, 0));
        new SwingWorker<List<User>, Void>() {
            @Override
            protected List<User> doInBackground() {
                return ServerContext.getInstance().getAdminService().getEnrolledStudentsList(courseId);
            }

            @Override
            protected void done() {
                try {
                    List<User> list = get();
                    DefaultTableModel m = new DefaultTableModel(new String[]{"MSSV", "Họ Tên", "Lớp", "Email"}, 0);
                    for (User u : list) {
                        m.addRow(new Object[]{u.getStudentId(), u.getFullName(), u.getClassName(), u.getEmail()});
                    }
                    JTable tbl = new JTable(m);
                    tbl.setRowHeight(24);
                    JScrollPane sp = new JScrollPane(tbl);
                    sp.setPreferredSize(new Dimension(560, 280));
                    JOptionPane.showMessageDialog(AdminCoursesPanel.this, sp,
                            "Sinh viên đã đăng ký: " + courseId + " (" + list.size() + " SV)",
                            JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(AdminCoursesPanel.this, e.getMessage(), "Lỗi", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}
