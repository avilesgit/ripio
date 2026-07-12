package com.hackathon.geomap.persistence;

import com.hackathon.geomap.model.GeoPoint;
import com.hackathon.geomap.model.RecyclePoint;
import com.hackathon.geomap.model.Reward;
import java.awt.Color;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Persistencia MySQL para los puntos, recompensas, registro y canjes. */
public final class GeoMapDatabase {
    private final String url;
    private final String user;
    private final String password;

    public GeoMapDatabase() {
        url = value("GEOMAP_DB_URL", "jdbc:mysql://localhost:3306/geomap_demo?serverTimezone=UTC");
        user = value("GEOMAP_DB_USER", "root");
        password = value("GEOMAP_DB_PASSWORD", "");
    }

    public void initialize(List<RecyclePoint> initialPoints) {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS recycle_points (id INT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(140) NOT NULL UNIQUE, latitude DECIMAL(10,7) NOT NULL, longitude DECIMAL(10,7) NOT NULL, activation_radius DECIMAL(6,2) NOT NULL, color_hex CHAR(7) NOT NULL)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS rewards (id INT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(160) NOT NULL, cost INT NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS activity_log (id INT AUTO_INCREMENT PRIMARY KEY, activity_type VARCHAR(24) NOT NULL, description VARCHAR(255) NOT NULL, points_delta INT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS redemptions (id INT AUTO_INCREMENT PRIMARY KEY, reward_id INT NOT NULL, cost INT NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, CONSTRAINT fk_redemption_reward FOREIGN KEY (reward_id) REFERENCES rewards(id))");
            seedPoints(connection, initialPoints);
            seedRewards(connection);
        } catch (SQLException e) {
            throw unavailable(e);
        }
    }

    public List<RecyclePoint> loadPoints() {
        List<RecyclePoint> result = new ArrayList<>();
        String sql = "SELECT name, latitude, longitude, activation_radius, color_hex FROM recycle_points ORDER BY id";
        try (Connection connection = open(); PreparedStatement ps = connection.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(new RecyclePoint(rs.getString("name"), new GeoPoint(rs.getDouble("latitude"), rs.getDouble("longitude")), rs.getDouble("activation_radius"), Color.decode(rs.getString("color_hex"))));
            }
            return result;
        } catch (SQLException e) { throw unavailable(e); }
    }

    public List<Reward> loadRewards() {
        List<Reward> result = new ArrayList<>();
        try (Connection connection = open(); PreparedStatement ps = connection.prepareStatement("SELECT id, name, cost FROM rewards WHERE active = TRUE ORDER BY cost"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) result.add(new Reward(rs.getInt("id"), rs.getString("name"), rs.getInt("cost")));
            return result;
        } catch (SQLException e) { throw unavailable(e); }
    }

    public List<String> loadActivityLog() {
        List<String> result = new ArrayList<>();
        try (Connection connection = open(); PreparedStatement ps = connection.prepareStatement("SELECT description FROM activity_log ORDER BY created_at DESC, id DESC"); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) result.add(rs.getString(1));
            return result;
        } catch (SQLException e) { throw unavailable(e); }
    }

    public int getBalance() {
        try (Connection connection = open(); Statement statement = connection.createStatement(); ResultSet rs = statement.executeQuery("SELECT COALESCE(SUM(points_delta), 0) FROM activity_log")) {
            rs.next(); return rs.getInt(1);
        } catch (SQLException e) { throw unavailable(e); }
    }

    public void recordSelfie(String pointName, int points) {
        insertActivity("selfie", "+" + points + " pts - " + pointName, points);
    }

    public boolean redeem(Reward reward) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                int balance;
                try (Statement statement = connection.createStatement(); ResultSet rs = statement.executeQuery("SELECT COALESCE(SUM(points_delta), 0) FROM activity_log")) { rs.next(); balance = rs.getInt(1); }
                if (balance < reward.cost()) { connection.rollback(); return false; }
                try (PreparedStatement redemption = connection.prepareStatement("INSERT INTO redemptions(reward_id, cost) VALUES (?, ?)"); PreparedStatement activity = connection.prepareStatement("INSERT INTO activity_log(activity_type, description, points_delta) VALUES (?, ?, ?)")) {
                    redemption.setInt(1, reward.id()); redemption.setInt(2, reward.cost()); redemption.executeUpdate();
                    activity.setString(1, "redemption"); activity.setString(2, "Canje: " + reward.name()); activity.setInt(3, -reward.cost()); activity.executeUpdate();
                }
                connection.commit(); return true;
            } catch (SQLException e) { connection.rollback(); throw e; }
        } catch (SQLException e) { throw unavailable(e); }
    }

    private void insertActivity(String type, String description, int delta) {
        try (Connection connection = open(); PreparedStatement ps = connection.prepareStatement("INSERT INTO activity_log(activity_type, description, points_delta) VALUES (?, ?, ?)")) {
            ps.setString(1, type); ps.setString(2, description); ps.setInt(3, delta); ps.executeUpdate();
        } catch (SQLException e) { throw unavailable(e); }
    }

    private void seedPoints(Connection connection, List<RecyclePoint> points) throws SQLException {
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM recycle_points")) {
            rs.next(); if (rs.getInt(1) != 0) return;
        }
        try (PreparedStatement ps = connection.prepareStatement("INSERT INTO recycle_points(name, latitude, longitude, activation_radius, color_hex) VALUES (?, ?, ?, ?, ?)") ) {
            for (RecyclePoint point : points) { ps.setString(1, point.getName()); ps.setDouble(2, point.getLocation().getLat()); ps.setDouble(3, point.getLocation().getLon()); ps.setDouble(4, point.getActivationRadiusMeters()); ps.setString(5, String.format("#%02x%02x%02x", point.getColor().getRed(), point.getColor().getGreen(), point.getColor().getBlue())); ps.addBatch(); }
            ps.executeBatch();
        }
    }

    private void seedRewards(Connection connection) throws SQLException {
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM rewards")) { rs.next(); if (rs.getInt(1) != 0) return; }
        try (PreparedStatement ps = connection.prepareStatement("INSERT INTO rewards(name, cost) VALUES (?, ?)") ) {
            String[] names = {"10% de descuento", "20% de descuento", "Producto reciclado gratis"}; int[] costs = {50, 100, 200};
            for (int i = 0; i < names.length; i++) { ps.setString(1, names[i]); ps.setInt(2, costs[i]); ps.addBatch(); } ps.executeBatch();
        }
    }

    private Connection open() throws SQLException { return DriverManager.getConnection(url, user, password); }
    private static String value(String name, String fallback) { String value = System.getenv(name); return value == null || value.isBlank() ? fallback : value; }
    private static IllegalStateException unavailable(SQLException e) { return new IllegalStateException("No se pudo conectar a MySQL. Inicia MySQL en XAMPP e importa database/schema.sql. " + e.getMessage(), e); }
}
