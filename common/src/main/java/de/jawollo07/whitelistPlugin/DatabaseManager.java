package de.jawollo07.whitelistPlugin;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

public class DatabaseManager {
    private DatabaseConfig config;
    private final PluginLogger logger;
    private Connection connection;

    public DatabaseManager(DatabaseConfig config, PluginLogger logger) {
        this.config = config;
        this.logger = logger;
    }

    public synchronized boolean connect() {
        try {
            Class.forName("org.mariadb.jdbc.Driver");
            Properties properties = new Properties();
            properties.setProperty("user", config.username());
            properties.setProperty("password", config.password());
            properties.setProperty("connectTimeout", "5000");
            properties.setProperty("socketTimeout", "10000");
            connection = DriverManager.getConnection(config.url(), properties);
            createTables();
            logger.info("MySQL/MariaDB-Datenbank erfolgreich verbunden.");
            return true;
        } catch (Exception e) {
            logger.error("Fehler beim Verbinden mit der MySQL/MariaDB-Datenbank.", e);
            disconnect();
            return false;
        }
    }

    public synchronized boolean reconnect() {
        disconnect();
        return connect();
    }

    public synchronized boolean reconfigure(DatabaseConfig newConfig) {
        DatabaseConfig previousConfig = config;
        Connection previousConnection = connection;
        config = newConfig;
        connection = null;

        if (!connect()) {
            config = previousConfig;
            connection = previousConnection;
            return false;
        }

        closeConnection(previousConnection);
        return true;
    }

    public synchronized boolean isConnected() {
        try {
            return requireConnection().isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    private Connection requireConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            throw new SQLException("MySQL/MariaDB-Datenbank ist nicht verbunden.");
        }
        return connection;
    }

    private void createTables() throws SQLException {
        String whitelistSql = """
            CREATE TABLE IF NOT EXISTS whitelist (
                uuid CHAR(36) NOT NULL PRIMARY KEY,
                username VARCHAR(32) NOT NULL,
                added_by VARCHAR(255) NOT NULL,
                added_at BIGINT NOT NULL,
                expires_at BIGINT NULL,
                reason TEXT NULL
            ) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
            """;
        String settingsSql = """
            CREATE TABLE IF NOT EXISTS plugin_settings (
                setting_key VARCHAR(64) NOT NULL PRIMARY KEY,
                setting_value VARCHAR(32) NOT NULL
            ) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
            """;
        try (Statement statement = requireConnection().createStatement()) {
            statement.execute(whitelistSql);
            statement.execute(settingsSql);
            statement.executeUpdate("""
                    INSERT IGNORE INTO plugin_settings (setting_key, setting_value)
                    VALUES ('whitelist_enabled', 'true');
                    """);
        }
    }

    public synchronized void disconnect() {
        Connection currentConnection = connection;
        connection = null;
        closeConnection(currentConnection);
    }

    private void closeConnection(Connection currentConnection) {
        try {
            if (currentConnection != null && !currentConnection.isClosed()) {
                currentConnection.close();
                logger.info("MySQL/MariaDB-Datenbankverbindung geschlossen.");
            }
        } catch (SQLException e) {
            logger.error("Fehler beim Schließen der MySQL/MariaDB-Verbindung.", e);
        }
    }

    public synchronized boolean addPlayerToWhitelist(
            UUID uuid, String username, String addedBy, long addedAt, long expiresAt, String reason) {
        String sql = """
            INSERT INTO whitelist (uuid, username, added_by, added_at, expires_at, reason)
            VALUES (?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE
                username = VALUES(username),
                added_by = VALUES(added_by),
                added_at = VALUES(added_at),
                expires_at = VALUES(expires_at),
                reason = VALUES(reason);
            """;
        try (PreparedStatement statement = requireConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setString(2, username);
            statement.setString(3, addedBy);
            statement.setLong(4, addedAt);
            statement.setLong(5, expiresAt);
            statement.setString(6, reason);
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            logger.error("Fehler beim Speichern von Spieler " + username, e);
            return false;
        }
    }

    public synchronized boolean removePlayerFromWhitelist(UUID uuid) {
        String sql = "DELETE FROM whitelist WHERE uuid = ?";
        try (PreparedStatement statement = requireConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            logger.error("Fehler beim Entfernen von Spieler mit UUID " + uuid, e);
            return false;
        }
    }

    public synchronized boolean isWhitelistEnabled() {
        String sql = "SELECT setting_value FROM plugin_settings WHERE setting_key = 'whitelist_enabled'";
        try (PreparedStatement statement = requireConnection().prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            if (resultSet.next()) {
                String value = resultSet.getString("setting_value");
                if ("false".equalsIgnoreCase(value)) {
                    return false;
                }
                if ("true".equalsIgnoreCase(value)) {
                    return true;
                }
                logger.error("Ungültiger Wert für whitelist_enabled in der Datenbank: " + value, null);
            }
        } catch (SQLException e) {
            logger.error("Fehler beim Abrufen des Whitelist-Status.", e);
        }
        return true;
    }

    public synchronized boolean setWhitelistEnabled(boolean enabled) {
        String sql = """
            INSERT INTO plugin_settings (setting_key, setting_value)
            VALUES ('whitelist_enabled', ?)
            ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value);
            """;
        try (PreparedStatement statement = requireConnection().prepareStatement(sql)) {
            statement.setString(1, Boolean.toString(enabled));
            statement.executeUpdate();
            return true;
        } catch (SQLException e) {
            logger.error("Fehler beim Setzen des Whitelist-Status.", e);
            return false;
        }
    }

    public synchronized boolean isPlayerWhitelisted(UUID uuid) {
        String sql = """
            SELECT 1 FROM whitelist
            WHERE uuid = ?
              AND (expires_at IS NULL OR expires_at = 0 OR expires_at > ?);
            """;
        try (PreparedStatement statement = requireConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            statement.setLong(2, System.currentTimeMillis());
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        } catch (SQLException e) {
            logger.error("Fehler beim Prüfen der Whitelist für UUID " + uuid, e);
            return false;
        }
    }

    public synchronized WhitelistEntry getPlayerInfo(UUID uuid) {
        String sql = """
            SELECT uuid, username, added_by, added_at, expires_at, reason
            FROM whitelist WHERE uuid = ?;
            """;
        try (PreparedStatement statement = requireConnection().prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    long addedAt = resultSet.getLong("added_at");
                    long expiresAt = resultSet.getLong("expires_at");
                    boolean expiresAtIsNull = resultSet.wasNull();
                    return new WhitelistEntry(
                            resultSet.getString("uuid"),
                            resultSet.getString("username"),
                            resultSet.getString("added_by"),
                            addedAt,
                            expiresAtIsNull ? null : expiresAt,
                            resultSet.getString("reason"));
                }
            }
        } catch (SQLException e) {
            logger.error("Fehler beim Laden der UUID " + uuid, e);
        }
        return null;
    }

    public synchronized WhitelistPage getWhitelistPage(int page, int pageSize) throws SQLException {
        if (page < 1 || pageSize < 1) {
            throw new IllegalArgumentException("Page and page size must be positive.");
        }

        long now = System.currentTimeMillis();
        String countSql = """
            SELECT COUNT(*) FROM whitelist
            WHERE expires_at IS NULL OR expires_at = 0 OR expires_at > ?;
            """;
        int totalCount;
        try (PreparedStatement statement = requireConnection().prepareStatement(countSql)) {
            statement.setLong(1, now);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                totalCount = resultSet.getInt(1);
            }
        }

        int totalPages = (int) (((long) totalCount + pageSize - 1) / pageSize);
        long offset = (long) (page - 1) * pageSize;
        String listSql = """
            SELECT uuid, username, added_by, added_at, expires_at, reason
            FROM whitelist
            WHERE expires_at IS NULL OR expires_at = 0 OR expires_at > ?
            ORDER BY username, uuid
            LIMIT ? OFFSET ?;
            """;
        List<WhitelistEntry> entries = new ArrayList<>();
        try (PreparedStatement statement = requireConnection().prepareStatement(listSql)) {
            statement.setLong(1, now);
            statement.setInt(2, pageSize);
            statement.setLong(3, offset);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    long addedAt = resultSet.getLong("added_at");
                    long expiresAt = resultSet.getLong("expires_at");
                    boolean expiresAtIsNull = resultSet.wasNull();
                    entries.add(new WhitelistEntry(
                            resultSet.getString("uuid"),
                            resultSet.getString("username"),
                            resultSet.getString("added_by"),
                            addedAt,
                            expiresAtIsNull ? null : expiresAt,
                            resultSet.getString("reason")));
                }
            }
        }
        return new WhitelistPage(List.copyOf(entries), totalCount, page, totalPages);
    }

    public record WhitelistPage(List<WhitelistEntry> entries, int totalCount, int page, int totalPages) {
    }
}
