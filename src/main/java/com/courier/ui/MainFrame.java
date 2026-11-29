package com.courier.ui;

import com.courier.service.AdminSession;
import com.courier.service.AuthenticationService;
import com.courier.service.CustomerService;
import com.courier.service.DispatchService;
import com.courier.service.PaymentService;
import com.courier.service.ReportService;
import com.courier.service.ShipperService;
import com.courier.service.ShipmentService;
import com.courier.service.TrackingService;
import com.courier.service.VehicleService;
import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Objects;

public class MainFrame extends JFrame {

    private final AuthenticationService authenticationService;
    private final AdminSession session;
    private boolean closed;
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel contentPanel = new JPanel(cardLayout);

    public MainFrame(AuthenticationService authenticationService, AdminSession session) {
        super("SwiftShip - Quản lý chuyển phát");
        this.authenticationService = Objects.requireNonNull(authenticationService);
        if (session == null || !session.isValid()) {
            throw new IllegalArgumentException("A valid admin session is required.");
        }
        this.session = session;

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exitApplication();
            }
        });
        setSize(1100, 700);
        setLocationRelativeTo(null);

        // Thanh menu trên cùng
        JMenuBar menuBar = new JMenuBar();

        JMenu systemMenu = new JMenu("Hệ thống");
        JMenuItem logoutItem = new JMenuItem("Đăng xuất");
        JMenuItem exitItem = new JMenuItem("Thoát");

        logoutItem.addActionListener(e -> logout());

        exitItem.addActionListener(e -> exitApplication());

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
        VehicleService vehicleService = new VehicleService();
        CustomerService customerService = new CustomerService();
        ReportService reportService = new ReportService();
        for (String function : functions) {

            JPanel panel;

            if (function.equals("Dashboard")) {
                panel = new DashboardPanel(reportService, session);
            }else if(function.equals("Khách hàng")){
                panel = new CustomerPanel(customerService, session);
            }else if(function.equals("Shipper")){
                panel = new ShipperPanel(new ShipperService(), vehicleService, session);
            }else if(function.equals("Phương tiện")){
                panel = new VehiclePanel(vehicleService, session);
            }else if(function.equals("Vận đơn")){
                panel = new ShipmentPanel(new ShipmentService(), customerService, session);
            }else if(function.equals("Điều phối")){
                panel = new DispatchPanel(new DispatchService(), session);
            }else if(function.equals("Theo dõi")){
                panel = new TrackingPanel(new TrackingService(), session);
            }else if(function.equals("Thanh toán / COD")){
                panel = new PaymentPanel(new PaymentService(), session);
            }else if(function.equals("Báo cáo")){
                panel = new ReportPanel(reportService, session);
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

    private void logout() {
        if (closed) return;
        dispose();
        new LoginFrame(authenticationService).setVisible(true);
    }

    private void exitApplication() {
        if (closed) return;
        dispose();
        System.exit(0);
    }

    @Override
    public void dispose() {
        closed = true;
        if (authenticationService != null) authenticationService.logout(session);
        super.dispose();
    }
}
