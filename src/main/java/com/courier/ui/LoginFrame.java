
package com.courier.ui;

import com.courier.service.AdminSession;
import com.courier.service.AuthenticationService;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

public final class LoginFrame extends JFrame {

    private static final String AUTH_FAILED = "Tên đăng nhập hoặc mật khẩu không đúng.";
    private static final String DATA_ERROR = "Không thể truy cập dữ liệu đăng nhập. Vui lòng thử lại.";
    private final AuthenticationService authenticationService;
    private final JTextField username = new JTextField(22);
    private final JPasswordField password = new JPasswordField(22);
    private final JButton enter = new JButton("Đăng nhập");
    private boolean loginInProgress;
    private volatile boolean closed;

    public LoginFrame(AuthenticationService authenticationService) {
        super("SwiftShip - Đăng nhập");
        this.authenticationService = Objects.requireNonNull(authenticationService);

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

        JButton exit = new JButton("Thoát");
        exit.setDefaultCapable(false);

        enter.addActionListener(e -> login());
        exit.addActionListener(e -> dispose());

        actions.add(enter);
        actions.add(exit);

        bottom.add(actions, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(enter);

        setSize(520, 285);
        setLocationRelativeTo(null);
    }

    private void login() {
        if (loginInProgress || closed) return;

        String enteredUsername = username.getText();
        char[] enteredPassword = password.getPassword();
        password.setText("");
        if (enteredUsername.trim().isEmpty() || enteredPassword.length == 0) {
            Arrays.fill(enteredPassword, '\0');
            showMessage(AUTH_FAILED);
            return;
        }

        setBusy(true);
        SwingWorker<Optional<AdminSession>, Void> worker = new SwingWorker<>() {
            @Override
            protected Optional<AdminSession> doInBackground() throws SQLException {
                try {
                    if (closed) return Optional.empty();
                    Optional<AdminSession> result = authenticationService.login(enteredUsername, enteredPassword);
                    if (closed || isCancelled()) {
                        result.ifPresent(authenticationService::logout);
                        return Optional.empty();
                    }
                    return result;
                } finally {
                    Arrays.fill(enteredPassword, '\0');
                }
            }

            @Override
            protected void done() {
                AdminSession receivedSession = null;
                boolean transferred = false;
                try {
                    Optional<AdminSession> result = get();
                    receivedSession = result.orElse(null);
                    if (closed || !isDisplayable()) return;
                    if (result.isEmpty() || !result.get().isValid()) {
                        showMessage(AUTH_FAILED);
                        return;
                    }
                    MainFrame mainFrame = new MainFrame(authenticationService, result.get());
                    mainFrame.setVisible(true);
                    transferred = true;
                    dispose();
                } catch (CancellationException e) {
                    // Also wipe below if canceled before doInBackground could run.
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    showMessage(DATA_ERROR);
                } catch (ExecutionException e) {
                    showMessage(e.getCause() instanceof SQLException ? DATA_ERROR
                            : "Đã xảy ra lỗi khi đăng nhập. Vui lòng thử lại.");
                } finally {
                    if (receivedSession != null && !transferred) {
                        authenticationService.logout(receivedSession);
                    }
                    Arrays.fill(enteredPassword, '\0');
                    if (!closed) setBusy(false);
                }
            }
        };
        // Closing invalidates unused results; cancel(true) cannot guarantee JDBC has stopped.
        try {
            worker.execute();
        } catch (RuntimeException e) {
            Arrays.fill(enteredPassword, '\0');
            setBusy(false);
            showMessage(DATA_ERROR);
        }
    }

    private void setBusy(boolean busy) {
        loginInProgress = busy;
        enter.setEnabled(!busy);
        username.setEnabled(!busy);
        password.setEnabled(!busy);
    }

    private void showMessage(String message) {
        if (!closed && isDisplayable()) {
            JOptionPane.showMessageDialog(this, message, "Đăng nhập", JOptionPane.WARNING_MESSAGE);
        }
    }

    @Override
    public void dispose() {
        closed = true;
        password.setText("");
        super.dispose();
    }
}
