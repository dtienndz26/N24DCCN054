
package com.courier.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

public final class LoginFrame extends JFrame {

    private final JTextField username = new JTextField(22);
    private final JPasswordField password = new JPasswordField(22);

    public LoginFrame() {
        super("SwiftShip - Đăng nhập");

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        // Panel chính
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(18, 22, 17, 22));
        setContentPane(root);

        // Tiêu đề
        JPanel header = new JPanel(new GridLayout(2, 1, 0, 4));

        JLabel title = new JLabel(
                "SWIFTSHIP - QUẢN LÝ CHUYỂN PHÁT"
        );
        title.setFont(title.getFont().deriveFont(Font.BOLD, 16f));

        JLabel description = new JLabel("Đăng nhập hệ thống");

        header.add(title);
        header.add(description);

        root.add(header, BorderLayout.NORTH);

        // Form tài khoản
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(
                BorderFactory.createTitledBorder("Thông tin tài khoản")
        );

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(8, 10, 8, 10);
        c.anchor = GridBagConstraints.LINE_START;
        c.fill = GridBagConstraints.HORIZONTAL;

        // Tên đăng nhập
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 0;
        form.add(new JLabel("Tên đăng nhập:"), c);

        c.gridx = 1;
        c.weightx = 1;
        form.add(username, c);

        // Mật khẩu
        c.gridx = 0;
        c.gridy = 1;
        c.weightx = 0;
        form.add(new JLabel("Mật khẩu:"), c);

        c.gridx = 1;
        c.weightx = 1;
        form.add(password, c);

        root.add(form, BorderLayout.CENTER);

        // Các nút chức năng
        JPanel bottom = new JPanel(new BorderLayout());
        JPanel actions = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 8, 0)
        );

        JButton enter = new JButton("Đăng nhập");
        JButton exit = new JButton("Thoát");

        enter.addActionListener(e -> openMainFrame());
        exit.addActionListener(e -> dispose());

        actions.add(enter);
        actions.add(exit);

        bottom.add(actions, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(enter);

        setSize(520, 285);
        setLocationRelativeTo(null);
    }

    private void openMainFrame() {
        MainFrame mainFrame = new MainFrame();
        mainFrame.setVisible(true);
        dispose();
    }
}
