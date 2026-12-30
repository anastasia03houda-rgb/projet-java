package ma.emsi.internova.dao;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.Optional;
import ma.emsi.internova.model.Utilisateur;

public final class UtilisateurDAO {

    // Création d'un utilisateur
    public long creer(Connection cn, Utilisateur u,
                      String hash, String sel) throws SQLException {

        if (u.getRole() == null
                || u.getRole() == Utilisateur.Role.RESPONSABLE) {

            throw new IllegalArgumentException(
                "Rôle interdit à l'inscription."
            );
        }

        String sql = """
            INSERT INTO utilisateurs
            (email, mot_de_passe_hash, sel, role, actif)
            VALUES (?, ?, ?, ?, ?)
            """;

        try (PreparedStatement ps = cn.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, u.getEmail());
            ps.setString(2, hash);
            ps.setString(3, sel);
            ps.setString(4, u.getRole().name());
            ps.setBoolean(5, u.isActif());

            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {

                if (keys.next()) {
                    return keys.getLong(1);
                }

                throw new SQLException(
                    "Identifiant introuvable après insertion."
                );
            }
        }
    }

    // Recherche d'un utilisateur par e-mail
    public Optional<Utilisateur> trouverParEmail(
            Connection cn, String email) throws SQLException {

        String sql = """
            SELECT id, email, role, actif, date_creation
            FROM utilisateurs
            WHERE email = ?
            """;

        try (PreparedStatement ps = cn.prepareStatement(sql)) {

            ps.setString(1, email.strip());

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next()) {
                    return Optional.empty();
                }

                return Optional.of(new Utilisateur(
                    rs.getLong("id"),
                    rs.getString("email"),
                    Utilisateur.Role.valueOf(
                        rs.getString("role")
                    ),
                    rs.getBoolean("actif"),
                    rs.getObject(
                        "date_creation",
                        LocalDateTime.class
                    )
                ));
            }
        }
    }      // Authentification d'un utilisateur
    public Optional<Utilisateur> authentifier(
            Connection cn, String email, char[] password)
            throws SQLException, java.security.GeneralSecurityException {

        if (email == null || email.isBlank()) {
            return Optional.empty();
        }

        String sql = """
            SELECT id, email, role, actif, date_creation,
                   sel, mot_de_passe_hash
            FROM utilisateurs
            WHERE email = ?
            """;

        try (PreparedStatement ps = cn.prepareStatement(sql)) {

            ps.setString(1, email.strip());

            try (ResultSet rs = ps.executeQuery()) {

                if (!rs.next() || !rs.getBoolean("actif")) {
                    return Optional.empty();
                }

                boolean ok =
                    ma.emsi.internova.util.PasswordUtil.verifyPassword(
                        password,
                        rs.getString("sel"),
                        rs.getString("mot_de_passe_hash")
                    );

                if (!ok) {
                    return Optional.empty();
                }

                return Optional.of(new Utilisateur(
                    rs.getLong("id"),
                    rs.getString("email"),
                    Utilisateur.Role.valueOf(
                        rs.getString("role")
                    ),
                    true,
                    rs.getObject(
                        "date_creation",
                        LocalDateTime.class
                    )
                ));
            }
        }
    }
}