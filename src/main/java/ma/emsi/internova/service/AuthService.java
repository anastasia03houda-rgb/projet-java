package ma.emsi.internova.service;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Optional;

import ma.emsi.internova.config.DatabaseConnection;
import ma.emsi.internova.dao.UtilisateurDAO;
import ma.emsi.internova.model.Utilisateur;
import ma.emsi.internova.validation.EmailValidator;

public final class AuthService {

    private final UtilisateurDAO dao = new UtilisateurDAO();

    // Authentification d'un utilisateur
    public Optional<Utilisateur> connecter(
            String email, String motDePasse)
            throws SQLException, GeneralSecurityException {

        // Vérification des champs
        if (!EmailValidator.isValid(email)
                || motDePasse == null
                || motDePasse.isBlank()) {

            return Optional.empty();
        }

        char[] password = motDePasse.toCharArray();

        try (var cn = DatabaseConnection.getConnection()) {

            return dao.authentifier(
                    cn,
                    email.strip(),
                    password
            );

        } finally {

            // Effacement du tableau temporaire
            Arrays.fill(password, (char) 0);
        }
    }
}