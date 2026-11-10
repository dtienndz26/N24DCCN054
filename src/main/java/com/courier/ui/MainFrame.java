package com.courier.ui;

import javax.swing.*;
import java.awt.*;

public class MainFrame extends JFrame {

    private final CardLayout cardLayout = new CardLayout();
    private final JPanel contentPanel = new JPanel(cardLayout);

    public MainFrame() {
        super("SwiftShip - Quản lý chuyển phát");

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(1100, 700);
        setLocationRelativeTo(null);

        // Thanh menu trên cùng
        JMenuBar menuBar = new JMenuBar();

        JMenu systemMenu = new JMenu("Hệ thống");
        JMenuItem logoutItem = new JMenuItem("Đăng xuất");
        JMenuItem exitItem = new JMenuItem("Thoát");

        logoutItem.addActionListener(e -> {
            new LoginFrame().setVisible(true);
            dispose();
        });

        exitItem.addActionListener(e -> System.exit(0));

        systemMenu.add(logoutItem);
        systemMenu.addSeparator();
        systemMenu.add(exitItem);

        menuBar.add(systemMenu);
        setJMenuBar(menuBar);

        //Danh sáchcác chức năng
        String[] functions = {
                "Dashboard",
                "Khách hàng",
                "Shipper",
                "Phương tiện",
                "Vận đơn",
                "Điều phối",
                "Theo dõi",
                "Thanh toán / COD",
                "Báo cáo"
        };

        JList<String> functionList = new JList<>(functions);

        functionList.setSelectionMode(
                ListSelectionModel.SINGLE_SELECTION
        );
        functionList.setFont(new Font("Segoe UI", Font.PLAIN, 16));
        functionList.setFixedCellHeight(45);
        functionList.setBorder(BorderFactory.createEmptyBorder(5, 8, 5, 8));

        JPanel leftPanel = new JPanel(new BorderLayout());
        leftPanel.setBorder(BorderFactory.createTitledBorder("Chức năng"));
        leftPanel.setPreferredSize(new Dimension(240, 0));

        leftPanel.add(
                new JScrollPane(functionList),
                BorderLayout.CENTER
        );

        add(leftPanel, BorderLayout.WEST);

        //Vùng nội dung chính
        contentPanel.add(
                new JLabel("Chọn một chức năng ở bên trái."),
                "HOME"
        );

        // Tạo các màn hình chức năng
        for (String function : functions) {

            JPanel panel;

            if (function.equals("Dashboard")) {
                panel = new DashboardPanel();
            }else if(function.equals("Khách hàng")){
                panel = new CustomerPanel();
            }
            else {
                panel = new JPanel(new BorderLayout());

                panel.add(
                        new JLabel("Màn hình: " + function),
                        BorderLayout.NORTH
                );
            }

            contentPanel.add(panel, function);
        }

        add(contentPanel, BorderLayout.CENTER);

        //Chuyển màn hình khi chọn chức năng
        functionList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                String selected = functionList.getSelectedValue();

                if (selected != null) {
                    cardLayout.show(contentPanel, selected);
                }
            }
        });

        //Thanh trạng thái dưới cùng
        JLabel statusBar = new JLabel(" Sẵn sàng");
        statusBar.setBorder(BorderFactory.createEtchedBorder());

        add(statusBar, BorderLayout.SOUTH);

        cardLayout.show(contentPanel, "HOME");
    }
}
