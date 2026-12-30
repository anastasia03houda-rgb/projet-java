package ma.emsi.internova.dao;

import java.sql.SQLException;
import java.util.UUID;

import ma.emsi.internova.config.DatabaseConnection;
import ma.emsi.internova.model.Utilisateur;
import ma.emsi.internova.util.PasswordUtil;

public class TestUtilisateurDAO {

    public static void main(String[] args) throws Exception {

        var dao = new UtilisateurDAO();

        String email = UUID.randomUUID() + "@example.org";

        var u = new Utilisateur(
            email, Utilisateur.Role.ETUDIANT
        );

        String sel = PasswordUtil.generateSalt();

        String hash = PasswordUtil.hashPassword(
            UUID.randomUUID().toString().toCharArray(), sel
        );

        try (var cn = DatabaseConnection.getConnection()) {

            cn.setAutoCommit(false);

            try {

                // Test d'insertion
                long id = dao.creer(cn, u, hash, sel);

                // Test de recherche
                var lu = dao.trouverParEmail(cn, email)
                        .orElseThrow();

                if (id <= 0
                        || lu.getId() != id
                        || !email.equals(lu.getEmail())
                        || !lu.isEtudiant()
                        || !lu.isActif()) {

                    throw new IllegalStateException(
                        "Données incorrectes"
                    );
                }

                System.out.println(
                    "Insertion et recherche OK"
                );

                // Test de doublon
                try {

                    dao.creer(cn, u, hash, sel);

                    throw new IllegalStateException(
                        "Doublon accepté"
                    );

                } catch (SQLException e) {

                    if (e.getErrorCode() != 1062) {
                        throw e;
                    }

                    System.out.println(
                        "Doublon refusé OK"
                    );
                }

            } finally {

                // Annulation des données de test
                cn.rollback();
            }

            cn.setAutoCommit(true);

            if (dao.trouverParEmail(cn, email).isPresent()) {

                throw new IllegalStateException(
                    "Compte test encore présent"
                );
            }

            System.out.println(
                "Rollback OK - aucun compte test conservé"
            );
        }
    }
}