package com.courier.ui;

import com.courier.model.Vehicle;
import com.courier.factory.VehicleFactory;
import com.courier.model.enums.*;
import com.courier.service.VehicleService;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;

public class VehiclePanel extends JPanel {
    private final VehicleService service;
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{
                    "ID",
                    "Biển số",
                    "Loại",
                    "Tải trọng (kg)",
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

    public VehiclePanel() {
        this(new VehicleService());
    }

    public VehiclePanel(VehicleService s) {
        service = s;
        setLayout(new BorderLayout(8, 8));
        add(new JLabel("QUẢN LÝ PHƯƠNG TIỆN"), BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        JPanel a = new JPanel();
        JButton add = new JButton("Thêm xe");
        JButton edit = new JButton("Sửa / đổi trạng thái");
        JButton del = new JButton("Xóa xe chưa dùng");
        JButton ref = new JButton("Làm mới");
        a.add(add);
        a.add(edit);
        a.add(del);
        a.add(ref);
        add(a, BorderLayout.SOUTH);
        add.addActionListener(e -> create());
        edit.addActionListener(e -> edit());
        del.addActionListener(e -> delete());
        ref.addActionListener(e -> load());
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
            for (Vehicle v : service.list()) {
                model.addRow(new Object[]{
                        v.getId(),
                        v.getPlateNumber(),
                        v.getClass().getSimpleName().toUpperCase(),
                        v.getCapacityKg(),
                        v.getStatus()
                });
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }

    private void create() {
        JTextField plate = new JTextField();
        JTextField cap = new JTextField();
        JComboBox<VehicleType> type =
                new JComboBox<>(VehicleType.values());
        Object[] f = {
                "Biển số", plate,
                "Loại xe", type,
                "Tải trọng kg", cap
        };
        if (JOptionPane.showConfirmDialog(
                this,
                f,
                "Thêm phương tiện",
                JOptionPane.OK_CANCEL_OPTION
        ) == JOptionPane.OK_OPTION) {
            try {
                service.create(
                        plate.getText(),
                        (VehicleType) type.getSelectedItem(),
                        new BigDecimal(cap.getText())
                );
                load();
            } catch (Exception e) {
                JOptionPane.showMessageDialog(this, e.getMessage());
            }
        }
    }

    private void edit() {
        int r = table.getSelectedRow();
        if (r < 0) {
            return;
        }
        try {
            int id = (int) model.getValueAt(r, 0);
            Vehicle old = service.list()
                    .stream()
                    .filter(x -> x.getId() == id)
                    .findFirst()
                    .orElseThrow();
            JTextField plate = new JTextField(old.getPlateNumber());
            JTextField cap = new JTextField(
                    old.getCapacityKg().toPlainString()
            );
            JComboBox<VehicleType> type =
                    new JComboBox<>(VehicleType.values());
            type.setSelectedItem(
                    VehicleType.valueOf(
                            old.getClass().getSimpleName().toUpperCase()
                    )
            );
            JComboBox<VehicleStatus> status =
                    new JComboBox<>(VehicleStatus.values());

            status.setSelectedItem(old.getStatus());
            Object[] f = {
                    "Biển số", plate,
                    "Loại", type,
                    "Tải trọng kg", cap,
                    "Trạng thái", status
            };
            if (JOptionPane.showConfirmDialog(
                    this,
                    f,
                    "Sửa xe #" + id,
                    JOptionPane.OK_CANCEL_OPTION
            ) == JOptionPane.OK_OPTION) {
                Vehicle v = VehicleFactory.create(
                        id,
                        plate.getText(),
                        (VehicleType) type.getSelectedItem(),
                        new BigDecimal(cap.getText()),
                        (VehicleStatus) status.getSelectedItem()
                );
                service.update(
                        v,
                        (VehicleType) type.getSelectedItem()
                );
                load();
            }
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }

    private void delete() {
        int r = table.getSelectedRow();
        if (r < 0) {
            return;
        }
        try {
            service.deleteUnused(
                    (int) model.getValueAt(r, 0)
            );
            load();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }
}
