package com.course.client.ui;

import com.course.client.network.ClientSocketManager;
import com.course.client.network.ServerPushListener;
import com.course.client.service.ClientService;
import com.course.client.state.ClientState;
import com.course.client.ui.util.UiUtil;
import com.course.common.constants.AppConstants;
import com.course.common.dto.EnrollmentDetailDto;
import com.course.common.dto.SearchCourseRequestDto;
import com.course.common.model.Course;
import com.course.common.protocol.Response;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Course catalog panel with Enter-to-search, column sorting, quick filters
 * (available slots, no schedule conflict, day filter), and real-time slot updates.
 */
public class CoursePanel extends JPanel implements ServerPushListener {
    private final JTextField txtSearch;
    private final JComboBox<String> cbSearchType;
    private final JButton btnSearch;
    private final JButton btnRefresh;
    private final JButton btnRegister;

    private final JCheckBox chkOnlyAvailable;
    private final JCheckBox chkNoConflict;
    private final JComboBox<String> cbDayFilter;

    private final JTable tableCourses;
    private final DefaultTableModel tableModel;
    private final TableRowSorter<DefaultTableModel> rowSorter;

    private final List<Course> currentCourses = new ArrayList<>();
    private final List<EnrollmentDetailDto> studentEnrollments = new ArrayList<>();
    private final Map<String, String> conflictDetailsByCourseId = new HashMap<>();
    private final Runnable onEnrollmentChanged;

    public CoursePanel(Runnable onEnrollmentChanged) {
        this.onEnrollmentChanged = onEnrollmentChanged;
        setLayout(new BorderLayout(10, 8));
        setBorder(new EmptyBorder(12, 12, 12, 12));

        // 1. Top Search & Quick Filter Toolbar
        JPanel topToolbar = new JPanel();
        topToolbar.setLayout(new BoxLayout(topToolbar, BoxLayout.Y_AXIS));

        JPanel searchBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        searchBar.add(new JLabel("Tìm kiếm:"));

        txtSearch = new JTextField(18);
        txtSearch.setPreferredSize(new Dimension(210, 32));
        txtSearch.putClientProperty("JTextField.placeholderText", "Tên môn, mã môn, giảng viên...");
        txtSearch.addActionListener(this::handleSearch);
        searchBar.add(txtSearch);

        cbSearchType = new JComboBox<>(new String[]{"Tất cả thông tin", "Tên học phần", "Mã môn học", "Giảng viên"});
        cbSearchType.setPreferredSize(new Dimension(150, 32));
        searchBar.add(cbSearchType);

        btnSearch = new JButton("Tìm kiếm");
        btnSearch.setBackground(UiUtil.PRIMARY_COLOR);
        btnSearch.setForeground(Color.WHITE);
        btnSearch.setPreferredSize(new Dimension(100, 32));
        btnSearch.addActionListener(this::handleSearch);
        searchBar.add(btnSearch);

        btnRefresh = new JButton("Làm mới");
        btnRefresh.setPreferredSize(new Dimension(90, 32));
        btnRefresh.addActionListener(e -> loadCourses());
        searchBar.add(btnRefresh);

        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 2));
        filterBar.add(new JLabel("Lọc nhanh:"));

        chkOnlyAvailable = new JCheckBox("Chỉ lớp còn chỗ");
        chkOnlyAvailable.addActionListener(e -> applyFilters());
        filterBar.add(chkOnlyAvailable);

        chkNoConflict = new JCheckBox("Không trùng lịch TKB");
        chkNoConflict.addActionListener(e -> applyFilters());
        filterBar.add(chkNoConflict);

        cbDayFilter = new JComboBox<>(new String[]{
                "Tất cả các thứ", "Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "Chủ Nhật"
        });
        cbDayFilter.setPreferredSize(new Dimension(145, 28));
        cbDayFilter.addActionListener(e -> applyFilters());
        filterBar.add(cbDayFilter);

        topToolbar.add(searchBar);
        topToolbar.add(filterBar);
        add(topToolbar, BorderLayout.NORTH);

        // 2. Center Table
        String[] columnNames = {
                "Mã lớp HP", "Mã môn", "Tên môn học", "Số TC", "Giảng viên",
                "Thứ", "Tiết BĐ", "Tiết KT", "Phòng", "Tổng số", "Slot còn lại", "Trạng thái"
        };

        tableModel = new DefaultTableModel(columnNames, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int columnIndex) {
                if (columnIndex == 3 || columnIndex == 6 || columnIndex == 7 || columnIndex == 9 || columnIndex == 10) {
                    return Integer.class;
                }
                return String.class;
            }
        };

        tableCourses = new JTable(tableModel);
        tableCourses.setRowHeight(30);
        tableCourses.setFont(UiUtil.REGULAR_FONT);
        tableCourses.getTableHeader().setFont(UiUtil.TITLE_FONT);
        tableCourses.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        rowSorter = new TableRowSorter<>(tableModel);
        tableCourses.setRowSorter(rowSorter);

        // Custom renderer for slot column
        DefaultTableCellRenderer slotRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                if (value instanceof Number) {
                    int remaining = ((Number) value).intValue();
                    if (remaining <= 0) {
                        setText("HẾT CHỖ (0)");
                        setFont(UiUtil.TITLE_FONT);
                        if (!isSelected) {
                            setForeground(UiUtil.COLOR_DANGER_RED);
                        }
                    } else if (remaining <= 5) {
                        setText("Chỉ còn " + remaining + " chỗ!");
                        setFont(UiUtil.TITLE_FONT);
                        if (!isSelected) {
                            setForeground(UiUtil.COLOR_WARNING_AMBER);
                        }
                    } else {
                        setText(remaining + " chỗ");
                        setFont(UiUtil.REGULAR_FONT);
                        if (!isSelected) {
                            setForeground(UiUtil.COLOR_SUCCESS_GREEN);
                        }
                    }
                }
                return c;
            }
        };
        tableCourses.getColumnModel().getColumn(10).setCellRenderer(slotRenderer);

        // Custom renderer for status column (Registered / Conflict / Available)
        DefaultTableCellRenderer statusRenderer = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
                Component c = super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
                setHorizontalAlignment(SwingConstants.CENTER);
                String statusStr = value != null ? value.toString() : "";
                int modelRow = table.convertRowIndexToModel(row);
                String courseId = String.valueOf(tableModel.getValueAt(modelRow, 0));

                if (!isSelected) {
                    if ("Đã ĐK".equals(statusStr)) {
                        setForeground(UiUtil.COLOR_SUCCESS_GREEN);
                        setFont(UiUtil.TITLE_FONT);
                    } else if (statusStr.startsWith("Trùng")) {
                        setForeground(UiUtil.COLOR_DANGER_RED);
                        setFont(UiUtil.TITLE_FONT);
                    } else {
                        setForeground(UIManager.getColor("Table.foreground"));
                        setFont(UiUtil.REGULAR_FONT);
                    }
                }
                setToolTipText(conflictDetailsByCourseId.get(courseId));
                return c;
            }
        };
        tableCourses.getColumnModel().getColumn(11).setCellRenderer(statusRenderer);

        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(SwingConstants.CENTER);
        for (int col : new int[]{0, 1, 3, 5, 6, 7, 8, 9}) {
            tableCourses.getColumnModel().getColumn(col).setCellRenderer(centerRenderer);
        }

        tableCourses.getColumnModel().getColumn(0).setPreferredWidth(100);
        tableCourses.getColumnModel().getColumn(1).setPreferredWidth(75);
        tableCourses.getColumnModel().getColumn(2).setPreferredWidth(205);
        tableCourses.getColumnModel().getColumn(3).setPreferredWidth(55);
        tableCourses.getColumnModel().getColumn(10).setPreferredWidth(120);
        tableCourses.getColumnModel().getColumn(11).setPreferredWidth(115);

        JScrollPane scrollPane = new JScrollPane(tableCourses);
        add(scrollPane, BorderLayout.CENTER);

        // 3. Bottom Action Bar
        JPanel actionBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 15, 8));
        btnRegister = new JButton("ĐĂNG KÝ HỌC PHẦN ĐÃ CHỌN");
        btnRegister.setFont(UiUtil.TITLE_FONT);
        btnRegister.setBackground(UiUtil.COLOR_SUCCESS_GREEN);
        btnRegister.setForeground(Color.WHITE);
        btnRegister.setPreferredSize(new Dimension(260, 38));
        btnRegister.addActionListener(this::handleRegister);
        actionBar.add(btnRegister);

        add(actionBar, BorderLayout.SOUTH);

        ClientSocketManager.getInstance().addPushListener(this);
        loadCourses();
    }

    public synchronized void setStudentEnrollments(List<EnrollmentDetailDto> enrollments) {
        studentEnrollments.clear();
        if (enrollments != null) {
            studentEnrollments.addAll(enrollments);
        }
        refreshCourseStatusColumn();
        applyFilters();
    }

    public void loadCourses() {
        btnRefresh.setEnabled(false);
        SwingWorker<List<Course>, Void> worker = new SwingWorker<>() {
            @Override
            protected List<Course> doInBackground() {
                return ClientService.getInstance().getCourses();
            }

            @Override
            protected void done() {
                btnRefresh.setEnabled(true);
                try {
                    List<Course> list = get();
                    updateTableData(list);
                } catch (Exception e) {
                    UiUtil.showError(CoursePanel.this, "Không thể tải danh sách học phần: " + e.getMessage(), "Lỗi");
                }
            }
        };
        worker.execute();
    }

    private void handleSearch(ActionEvent event) {
        String keyword = txtSearch.getText().trim();
        int searchIdx = cbSearchType.getSelectedIndex();
        SearchCourseRequestDto.SearchType type = SearchCourseRequestDto.SearchType.ALL;
        if (searchIdx == 1) type = SearchCourseRequestDto.SearchType.COURSE_NAME;
        else if (searchIdx == 2) type = SearchCourseRequestDto.SearchType.SUBJECT_CODE;
        else if (searchIdx == 3) type = SearchCourseRequestDto.SearchType.LECTURER;

        final SearchCourseRequestDto.SearchType finalType = type;
        btnSearch.setEnabled(false);

        SwingWorker<List<Course>, Void> worker = new SwingWorker<>() {
            @Override
            protected List<Course> doInBackground() {
                return ClientService.getInstance().searchCourses(keyword, finalType);
            }

            @Override
            protected void done() {
                btnSearch.setEnabled(true);
                try {
                    List<Course> list = get();
                    updateTableData(list);
                } catch (Exception e) {
                    UiUtil.showError(CoursePanel.this, "Lỗi tìm kiếm: " + e.getMessage(), "Lỗi");
                }
            }
        };
        worker.execute();
    }

    private synchronized void updateTableData(List<Course> courses) {
        currentCourses.clear();
        tableModel.setRowCount(0);

        if (courses != null) {
            currentCourses.addAll(courses);
            for (Course c : courses) {
                String status = computeStatusForCourse(c);
                tableModel.addRow(new Object[]{
                        c.getCourseId(),
                        c.getSubjectCode(),
                        c.getCourseName(),
                        c.getCredits(),
                        c.getLecturerName(),
                        AppConstants.getDayName(c.getDayOfWeek()),
                        c.getStartPeriod(),
                        c.getEndPeriod(),
                        c.getRoom(),
                        c.getMaxSlots(),
                        c.getRemainingSlots(),
                        status
                });
            }
        }
        applyFilters();
    }

    private synchronized void refreshCourseStatusColumn() {
        conflictDetailsByCourseId.clear();
        for (int i = 0; i < currentCourses.size() && i < tableModel.getRowCount(); i++) {
            Course c = currentCourses.get(i);
            String status = computeStatusForCourse(c);
            tableModel.setValueAt(status, i, 11);
        }
    }

    private String computeStatusForCourse(Course course) {
        if (course == null) {
            return "";
        }
        for (EnrollmentDetailDto e : studentEnrollments) {
            if (course.getCourseId().equals(e.getCourseId())) {
                conflictDetailsByCourseId.put(course.getCourseId(), "Bạn đã đăng ký lớp học phần này.");
                return "Đã ĐK";
            }
        }
        for (EnrollmentDetailDto e : studentEnrollments) {
            if (course.getSubjectCode().equalsIgnoreCase(e.getSubjectCode())) {
                conflictDetailsByCourseId.put(course.getCourseId(),
                        "Trùng mã môn với lớp đã ĐK: " + e.getCourseId() + " (" + e.getCourseName() + ")");
                return "Trùng môn";
            }
            if (course.getDayOfWeek() == e.getDayOfWeek()
                    && course.getStartPeriod() <= e.getEndPeriod()
                    && course.getEndPeriod() >= e.getStartPeriod()) {
                conflictDetailsByCourseId.put(course.getCourseId(),
                        String.format("Trùng lịch với %s (%s) vào %s tiết %d-%d",
                                e.getCourseName(), e.getCourseId(),
                                AppConstants.getDayName(e.getDayOfWeek()),
                                e.getStartPeriod(), e.getEndPeriod()));
                return "Trùng lịch";
            }
        }
        conflictDetailsByCourseId.remove(course.getCourseId());
        return "Có thể ĐK";
    }

    private void applyFilters() {
        final boolean onlyAvail = chkOnlyAvailable.isSelected();
        final boolean noConflict = chkNoConflict.isSelected();
        final int selectedDayIdx = cbDayFilter.getSelectedIndex(); // 0=All, 1..7 -> day 2..8
        final String expectedDayPrefix = selectedDayIdx > 0 ? AppConstants.getDayName(selectedDayIdx + 1) : null;

        rowSorter.setRowFilter(new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                if (onlyAvail) {
                    Object slotsObj = entry.getValue(10);
                    if (slotsObj instanceof Number && ((Number) slotsObj).intValue() <= 0) {
                        return false;
                    }
                }
                if (noConflict) {
                    String status = String.valueOf(entry.getValue(11));
                    if (status.startsWith("Trùng")) {
                        return false;
                    }
                }
                if (expectedDayPrefix != null) {
                    String dayText = String.valueOf(entry.getValue(5));
                    if (!expectedDayPrefix.equals(dayText)) {
                        return false;
                    }
                }
                return true;
            }
        });
    }

    private void handleRegister(ActionEvent event) {
        int viewRow = tableCourses.getSelectedRow();
        if (viewRow < 0) {
            UiUtil.showWarning(this, "Vui lòng chọn một lớp học phần trong bảng để đăng ký.", "Chưa chọn lớp");
            return;
        }

        int modelRow = tableCourses.convertRowIndexToModel(viewRow);
        String courseId = (String) tableModel.getValueAt(modelRow, 0);
        String courseName = (String) tableModel.getValueAt(modelRow, 2);
        int credits = ((Number) tableModel.getValueAt(modelRow, 3)).intValue();
        int remaining = ((Number) tableModel.getValueAt(modelRow, 10)).intValue();

        int currentCredits = ClientState.getInstance().getTotalEnrolledCredits();
        if (currentCredits + credits > AppConstants.MAX_CREDITS) {
            UiUtil.showError(this,
                    String.format("Không thể đăng ký: Tổng số tín chỉ sẽ là %d TC, vượt quá giới hạn tối đa %d TC cho phép!\n(Hiện có: %d TC + Môn này: %d TC)",
                            currentCredits + credits, AppConstants.MAX_CREDITS, currentCredits, credits),
                    "Vượt quá giới hạn tín chỉ (24 TC)");
            return;
        }

        if (remaining <= 0) {
            int confirm = JOptionPane.showConfirmDialog(this,
                    "Lớp học phần này hiện đã đầy (0 slot). Bạn vẫn muốn gửi yêu cầu đến máy chủ chứ?",
                    "Cảnh báo hết slot", JOptionPane.YES_NO_OPTION);
            if (confirm != JOptionPane.YES_OPTION) {
                return;
            }
        }

        btnRegister.setEnabled(false);
        SwingWorker<Response, Void> worker = new SwingWorker<>() {
            @Override
            protected Response doInBackground() {
                return ClientService.getInstance().registerCourse(courseId);
            }

            @Override
            protected void done() {
                btnRegister.setEnabled(true);
                try {
                    Response response = get();
                    if (response.isSuccess()) {
                        UiUtil.showInfo(CoursePanel.this,
                                "Đăng ký thành công lớp học phần: " + courseName + " (" + courseId + ") - " + credits + " TC",
                                "Đăng ký thành công");
                        if (onEnrollmentChanged != null) {
                            onEnrollmentChanged.run();
                        }
                    } else {
                        UiUtil.showError(CoursePanel.this,
                                "Đăng ký thất bại: " + response.getMessage(),
                                "Đăng ký không thành công");
                    }
                } catch (Exception e) {
                    UiUtil.showError(CoursePanel.this, "Lỗi đăng ký: " + e.getMessage(), "Lỗi mạng");
                }
            }
        };
        worker.execute();
    }

    @Override
    public void onCourseUpdated(String courseId, int remainingSlots) {
        SwingUtilities.invokeLater(() -> {
            for (int i = 0; i < tableModel.getRowCount(); i++) {
                if (courseId.equals(tableModel.getValueAt(i, 0))) {
                    tableModel.setValueAt(remainingSlots, i, 10);
                    break;
                }
            }
            for (Course c : currentCourses) {
                if (c.getCourseId().equals(courseId)) {
                    c.setRemainingSlots(remainingSlots);
                    break;
                }
            }
        });
    }

    @Override
    public void onForceLogout(String message) {
    }

    @Override
    public void onDisconnected(String reason) {
    }
}
