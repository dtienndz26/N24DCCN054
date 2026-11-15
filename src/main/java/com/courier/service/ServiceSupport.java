package com.courier.service;
import java.sql.Connection;
import java.sql.SQLException;

import com.courier.config.ConnectionFactory;

final class ServiceSupport {
    private ServiceSupport() {
    }

    static <T> T read(SqlWork<T> w) {
        try (Connection c = ConnectionFactory.getConnection()) {
            return w.run(c);
        } catch (Exception e) {
            if (e instanceof SQLException se) {
                throw new IllegalStateException(
                        "Không thể truy cập cơ sở dữ liệu: " + safe(se),
                        se
                );
            }
            throw new IllegalStateException(e);
        }
    }

    static <T> T tx(SqlWork<T> w) {
        try (Connection c = ConnectionFactory.getConnection()) {
            c.setAutoCommit(false);
            try {
                T v = w.run(c);
                c.commit();
                return v;
            } catch (Exception e) {
                try {
                    c.rollback();
                } catch (SQLException x) {
                    e.addSuppressed(x);
                }
                if (e instanceof RuntimeException r) {
                    throw r;
                }
                if (e instanceof SQLException s) {
                    throw new IllegalStateException(
                            "Giao dịch thất bại: " + safe(s),
                            s
                    );
                }
                throw new IllegalStateException(e);
            }
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Không thể kết nối cơ sở dữ liệu: " + safe(e),
                    e
            );
        }
    }

    private static String safe(SQLException e) {
        return e.getSQLState() != null
                && e.getSQLState().startsWith("23")
                ? "Dữ liệu vi phạm ràng buộc hoặc bị trùng."
                : e.getMessage();
    }

    @FunctionalInterface
    interface SqlWork<T> {
        T run(Connection c) throws Exception;
    }
}
