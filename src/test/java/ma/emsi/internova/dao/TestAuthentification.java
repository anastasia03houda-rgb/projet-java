package ma.emsi.internova.dao;

import java.util.UUID;

import ma.emsi.internova.config.DatabaseConnection;
import ma.emsi.internova.model.Utilisateur;
import ma.emsi.internova.util.PasswordUtil;

public class TestAuthentification {

    public static void main(String[] args) throws Exception {

        var dao = new UtilisateurDAO();

        String email = UUID.randomUUID() + "@example.org";

        char[] mdp = UUID.randomUUID()
                .toString().toCharArray();

        String sel = PasswordUtil.generateSalt();

        String hash = PasswordUtil.hashPassword(mdp, sel);

        var u = new Utilisateur(
                email, Utilisateur.Role.ETUDIANT
        );

        try (var cn = DatabaseConnection.getConnection()) {

            cn.setAutoCommit(false);

            try {

                // Test 1 : utilisateur inconnu
                if (dao.trouverParEmail(cn, email).isPresent()
                        || dao.authentifier(
                            cn, email, mdp).isPresent()) {

                    throw new IllegalStateException(
                        "Test e-mail inconnu échoué"
                    );
                }

                System.out.println(
                    "E-mail inconnu refusé OK"
                );

                // Test 2 : connexion correcte
                long id = dao.creer(cn, u, hash, sel);

                var compte = dao.authentifier(
                        cn, email, mdp
                ).orElseThrow();

                if (compte.getId() != id
                        || !compte.isEtudiant()) {

                    throw new IllegalStateException(
                        "Compte incorrect"
                    );
                }

                System.out.println(
                    "Connexion étudiant OK"
                );

                // Test 3 : mot de passe incorrect
                if (dao.authentifier(
                        cn,
                        email,
                        "mot de passe incorrect".toCharArray()
                ).isPresent()) {

                    throw new IllegalStateException(
                        "Mauvais mot de passe accepté"
                    );
                }

                System.out.println(
                    "Mauvais mot de passe refusé OK"
                );

                // Test 4 : désactivation du compte test
                try (var ps = cn.prepareStatement(
                    "UPDATE utilisateurs SET actif = 0 WHERE id = ?"
                )) {

                    ps.setLong(1, id);

                    if (ps.executeUpdate() != 1) {
                        throw new IllegalStateException(
                            "Désactivation impossible"
                        );
                    }
                }

                if (dao.authentifier(
                        cn, email, mdp).isPresent()) {

                    throw new IllegalStateException(
                        "Compte désactivé accepté"
                    );
                }

                System.out.println(
                    "Compte désactivé refusé OK"
                );

            } finally {

                cn.rollback();
            }

            // Test 5 : nettoyage des données
            if (dao.trouverParEmail(cn, email).isPresent()) {

                throw new IllegalStateException(
                    "Compte test encore présent"
                );
            }

            System.out.println("Rollback OK");
        }
    }
}