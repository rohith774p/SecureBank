package securebank.storage;

import java.sql.*;

public final class DatabaseConnection {
    private final String url, username, password;
    public DatabaseConnection(String url, String username, String password) {
        this.url = url; this.username = username; this.password = password;
    }
    public static DatabaseConnection fromEnvironment() {
        String url = System.getenv().getOrDefault("SB_DB_URL", "jdbc:mysql://localhost:3306/securebank?sslMode=REQUIRED");
        String user = System.getenv("SB_DB_USER");
        String pass = System.getenv("SB_DB_PASSWORD");
        if (!url.startsWith("jdbc:mysql://") || user == null || user.isBlank() || pass == null || pass.isBlank())
            throw new DataAccessException("Configure SB_DB_URL, SB_DB_USER and SB_DB_PASSWORD before using MySQL.");
        return new DatabaseConnection(url, user, pass);
    }
    public Connection open() throws SQLException { return DriverManager.getConnection(url, username, password); }
    public void check() {
        try (Connection c = open(); Statement s = c.createStatement()) {
            s.executeQuery("SELECT id FROM users LIMIT 1").close();
            s.executeQuery("SELECT account_number FROM accounts LIMIT 1").close();
            s.executeQuery("SELECT id FROM transactions LIMIT 1").close();
            s.executeQuery("SELECT id FROM audit_events LIMIT 1").close();
        } catch (SQLException e) {
            throw new DataAccessException("MySQL connection/schema check failed (SQLState " + e.getSQLState()
                    + "). Verify Connector/J, schema, TLS and environment variables.");
        }
    }
}
