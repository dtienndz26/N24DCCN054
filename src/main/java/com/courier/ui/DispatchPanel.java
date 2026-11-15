package com.courier.ui;

import com.courier.integration.*;
import com.courier.service.DispatchService;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;

public class DispatchPanel extends JPanel {
    private final DispatchService service;
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{
                    "Shipment ID",
                    "Mã vận đơn",
                    "Kg",
                    "Dịch vụ",
                    "Trạng thái"
            },
            0
    ) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JTable table = new JTable(model);

    public DispatchPanel() {
        this(com.courier.integration.Tv2Runtime.dispatchService());
    }

    public DispatchPanel(DispatchService s) {
        service = s;
        setLayout(new BorderLayout(8, 8));
        add(
                new JLabel("ĐIỀU PHỐI VẬN ĐƠN — chỉ hiển thị đơn CHỜ PHÂN CÔNG"),
                BorderLayout.NORTH
        );
        add(new JScrollPane(table), BorderLayout.CENTER);
        JPanel a = new JPanel();
        JButton assign = new JButton("Phân công");
        JButton unassign = new JButton("Bỏ phân công");
        JButton refresh = new JButton("Làm mới");
        a.add(assign);
        a.add(unassign);
        a.add(refresh);
        add(a, BorderLayout.SOUTH);
        assign.addActionListener(e -> assign());
        unassign.addActionListener(e -> unassign());
        refresh.addActionListener(e -> load());
        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentShown(java.awt.event.ComponentEvent e) {
                load();
            }
        });
    }

    private void load() {
        try {
            model.setRowCount(0);
            for (var s : service.listAssignable()) {
                model.addRow(new Object[]{
                        s.id(),
                        s.trackingCode(),
                        s.weightKg(),
                        s.serviceCode(),
                        s.status()
                });
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }

    private void assign() {
        int r = table.getSelectedRow();
        if (r < 0) {
            return;
        }
        try {
            String input = JOptionPane.showInputDialog(
                    this,
                    "Nhập Shipper ID (cần có xe ACTIVE):"
            );
            if (input == null) {
                return;
            }
            int id = service.assign(
                    (int) model.getValueAt(r, 0),
                    Integer.parseInt(input)
            );
            JOptionPane.showMessageDialog(
                    this,
                    "Đã tạo assignment #" + id
            );
            load();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(
                    this,
                    e.getMessage(),
                    "Không thể phân công",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    private void unassign() {
        try {
            String idText = JOptionPane.showInputDialog(
                    this,
                    "Nhập Shipment ID đang ở trạng thái ĐÃ PHÂN CÔNG:"
            );
            if (idText == null) {
                return;
            }
            String note = JOptionPane.showInputDialog(
                    this,
                    "Lý do bỏ phân công:"
            );
            if (note == null) {
                return;
            }
            service.unassign(
                    Integer.parseInt(idText.trim()),
                    note
            );
            load();

        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }
}
