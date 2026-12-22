package tigeax.customwings.database;

import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import tigeax.customwings.wing.Wing;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class SQLiteDatabase implements Database {

    private final Connection connection;

    public SQLiteDatabase(JavaPlugin plugin, File databaseFile) throws SQLException {
        File parent = databaseFile.getAbsoluteFile().getParentFile();

        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new SQLException("Could not create database directory");
        }

        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException("SQLite JDBC driver not found", e);
        }

        connection = DriverManager.getConnection(
                "jdbc:sqlite:" + databaseFile.getAbsolutePath()
        );

        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout=5000");
            statement.execute("PRAGMA journal_mode=WAL");

            statement.execute(
                    "CREATE TABLE IF NOT EXISTS player_data (" +
                            "uuid TEXT PRIMARY KEY," +
                            "wing TEXT," +
                            "hide_other_wings INTEGER," +
                            "show_wing INTEGER" +
                            ")"
            );
        } catch (SQLException e) {
            try {
                connection.close();
            } catch (SQLException closeException) {
                e.addSuppressed(closeException);
            }
            throw e;
        }
    }

    private synchronized void saveValue(String uuid, String column, Object value)
            throws SQLException {

        boolean autoCommit = connection.getAutoCommit();
        connection.setAutoCommit(false);

        try {
            try (PreparedStatement insert = connection.prepareStatement("INSERT OR IGNORE INTO player_data (uuid) VALUES (?)")) {
                insert.setString(1, uuid);
                insert.executeUpdate();
            }

            try (PreparedStatement update = connection.prepareStatement("UPDATE player_data SET " + column + " = ? WHERE uuid = ?")) {
                update.setObject(1, value);
                update.setString(2, uuid);
                update.executeUpdate();
            }

            try (PreparedStatement cleanup = connection.prepareStatement(
                    "DELETE FROM player_data WHERE uuid = ? " +
                            "AND wing IS NULL " +
                            "AND hide_other_wings IS NULL " +
                            "AND show_wing IS NULL"
            )) {
                cleanup.setString(1, uuid);
                cleanup.executeUpdate();
            }

            connection.commit();

        } catch (SQLException e) {
            connection.rollback();
            throw e;

        } finally {
            connection.setAutoCommit(autoCommit);
        }
    }

    private synchronized Object getValue(String uuid, String column)
            throws SQLException {

        try (PreparedStatement statement = connection.prepareStatement("SELECT " + column + " FROM player_data WHERE uuid = ?")) {
            statement.setString(1, uuid);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return result.getObject(1);
                }
            }
        }

        return null;
    }

    @Override
    public void savePlayerEquippedWing(Player player, Wing wing) {
        try {
            saveValue(
                    player.getUniqueId().toString(),
                    "wing",
                    wing == null ? null : wing.getConfig().getID()
            );
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save equipped wing", e);
        }
    }

    @Override
    public String getPlayerEquippedWingID(Player player) {
        try {
            Object value = getValue(player.getUniqueId().toString(), "wing");
            return value == null ? null : value.toString();

        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load equipped wing", e);
        }
    }

    @Override
    public void savePlayerHideOtherPlayerWings(Player player, boolean hide) {
        try {
            saveValue(player.getUniqueId().toString(), "hide_other_wings", hide ? 1 : null);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save hide setting", e);
        }
    }

    @Override
    public boolean getPlayerHideOtherPlayerWings(Player player) {
        try {
            Object value = getValue(player.getUniqueId().toString(), "hide_other_wings");
            return value != null && ((Number) value).intValue() != 0;

        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load hide setting", e);
        }
    }

    @Override
    public void savePlayerShowWing(Player player, boolean show) {
        try {
            saveValue(player.getUniqueId().toString(), "show_wing", show ? null : 0);
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to save show setting", e);
        }
    }

    @Override
    public boolean getPlayerShowWing(Player player) {
        try {
            Object value = getValue(player.getUniqueId().toString(), "show_wing");
            return value == null || ((Number) value).intValue() != 0;

        } catch (SQLException e) {
            throw new IllegalStateException("Failed to load show setting", e);
        }
    }

    @Override
    public synchronized void close() {
        try {
            if (!connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to close SQLite database", e);
        }
    }
}
