package com.courier;

import com.courier.ui.LoginFrame;
import com.courier.service.AuthenticationService;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class Main {

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            System.err.println("Không thể thiết lập giao diện: " + e.getMessage());
        }

        // Khởi chạy
        SwingUtilities.invokeLater(() -> {
            AuthenticationService authenticationService = new AuthenticationService();
            LoginFrame login = new LoginFrame(authenticationService);
            login.setVisible(true);
        });
    }
}
