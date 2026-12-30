package ma.emsi.internova.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

public final class DatabaseConnection {

    private static final String URL =
            "jdbc:mysql://127.0.0.1:3307/internova_db"
            + "?sslMode=REQUIRED"
            + "&connectionTimeZone=UTC"
            + "&connectTimeout=5000";

    private static final Path CONFIG_PATH = Path.of(
            System.getProperty("user.home"),
            ".internova",
            "mysql.env"
    );

    private DatabaseConnection() {
    }

    public static Connection getConnection() throws SQLException {

        Properties config = new Properties();

        try (InputStream input = Files.newInputStream(CONFIG_PATH)) {
            config.load(input);
        } catch (IOException e) {
            throw new SQLException(
                "Impossible de lire la configuration MySQL.", e
            );
        }

        String user = config.getProperty("MYSQL_USER");
        String password = config.getProperty("MYSQL_PASSWORD");

        if (user == null || user.isBlank()
                || password == null || password.isBlank()) {
            throw new SQLException(
                "Identifiants MySQL manquants."
            );
        }

        return DriverManager.getConnection(URL, user, password);
    }

    // Test de connexion à la base de données
    public static void main(String[] args) {

        String sql = """
            SELECT DATABASE(), VERSION(),
            (SELECT COUNT(*)
             FROM information_schema.tables
             WHERE table_schema = DATABASE()
             AND table_type = 'BASE TABLE')
            """;

        try (
            Connection connection = getConnection();
            Statement statement = connection.createStatement();
            ResultSet result = statement.executeQuery(sql)
        ) {

            if (result.next()) {
                System.out.println("Connexion MySQL réussie !");
                System.out.println("Base de données : "
                        + result.getString(1));
                System.out.println("Version MySQL : "
                        + result.getString(2));
                System.out.println("Nombre de tables : "
                        + result.getInt(3));
            }

        } catch (SQLException e) {
            System.err.println("Erreur de connexion MySQL.");
            e.printStackTrace();
        }
    }
}