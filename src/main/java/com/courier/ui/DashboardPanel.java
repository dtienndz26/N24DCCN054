
package com.courier.ui;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

public class DashboardPanel extends JPanel {

    public DashboardPanel() {

        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        //Khu vực phía trên
        JPanel topPanel = new JPanel(new BorderLayout(0, 10));

        JLabel title = new JLabel("TỔNG QUAN");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));

        topPanel.add(title, BorderLayout.NORTH);

        //Thống kê vận đơn
        JPanel statistics = new JPanel(new GridLayout(4, 2, 10, 8));
        javax.swing.border.TitledBorder border =
                BorderFactory.createTitledBorder("Thống kê vận đơn");
        border.setTitleFont(
                new Font("Segoe UI", Font.BOLD, 16)
        );

        statistics.setBorder(border);

        statistics.add(new JLabel("Tổng số vận đơn:"));
        statistics.add(new JLabel("6"));

        statistics.add(new JLabel("Chờ phân công:"));
        statistics.add(new JLabel("2"));

        statistics.add(new JLabel("Đang giao:"));
        statistics.add(new JLabel("2"));

        statistics.add(new JLabel("Đã giao:"));
        statistics.add(new JLabel("1"));
        // Thiết lập cỡ chữ cho toàn bộ phần thống kê
        Font statisticsFont = new Font("Segoe UI", Font.PLAIN, 17);

        for (Component component : statistics.getComponents()) {
            component.setFont(statisticsFont);
        }
        topPanel.add(statistics, BorderLayout.CENTER);
        add(topPanel, BorderLayout.NORTH);

        //bảng vận đơn of nhữn đơn gần đây
        String[] columns = {
                "Mã vận đơn",
                "Khách hàng",
                "Dịch vụ",
                "Trạng thái",
                "Ngày tạo"
        };

        Object[][] data = {
                {"VD0001", "Nguyễn Văn An", "Standard",
                        "Chờ phân công", "10/11/2026"},

                {"VD0002", "Trần Minh Huy", "Express",
                        "Đang giao", "10/11/2026"},

                {"VD0003", "Lê Thị Mai", "Same-day",
                        "Đã giao", "09/11/2026"},

                {"VD0004", "Phạm Quốc Bảo", "Standard",
                        "Chờ phân công", "10/11/2026"},

                {"VD0005", "Hoàng Thị Lan", "Express",
                        "Đang giao", "09/11/2026"},

                {"VD0006", "Đỗ Minh Khang", "Standard",
                        "Giao thất bại", "08/11/2026"}
        };

        DefaultTableModel model = new DefaultTableModel(
                data, columns
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setSelectionMode(
                ListSelectionModel.SINGLE_SELECTION
        );
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);

        JPanel tablePanel = new JPanel(new BorderLayout());

        tablePanel.setBorder(BorderFactory.createTitledBorder("Danh sách vận đơn gần đây"));

        tablePanel.add(
                new JScrollPane(table),
                BorderLayout.CENTER
        );

        add(tablePanel, BorderLayout.CENTER);

        //Ghi chú
        JLabel note = new JLabel("Test");

        add(note, BorderLayout.SOUTH);
    }
}
