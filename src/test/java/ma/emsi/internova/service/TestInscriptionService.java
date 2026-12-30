package ma.emsi.internova.service;

import java.util.UUID;

import ma.emsi.internova.config.DatabaseConnection;
import ma.emsi.internova.model.Utilisateur.Role;

public class TestInscriptionService {

    public static void main(String[] args) throws Exception {

        tester(Role.ETUDIANT);
        tester(Role.ENTREPRISE);

        System.out.println("Tests terminés OK");
    }

    private static void tester(Role role) throws Exception {

        var service = new InscriptionService();

        String email = UUID.randomUUID() + "@example.org";
        String mdp = UUID.randomUUID().toString();

        boolean etudiant = role == Role.ETUDIANT;

        // Inscription du compte
        long id = etudiant
            ? service.inscrireEtudiant(
                email, mdp, "Test", "Lina", "EMSI", "IIR"
            )
            : service.inscrireEntreprise(
                email, mdp, "Test SARL", "Informatique", "Rabat"
            );

        try {

            // Vérification des données enregistrées
            String sql = etudiant
                ? "SELECT nom, prenom, ecole, filiere "
                  + "FROM etudiants WHERE utilisateur_id = ?"
                : "SELECT raison_sociale, secteur, ville "
                  + "FROM entreprises WHERE utilisateur_id = ?";

            String[] valeurs = etudiant
                ? new String[]{"Test", "Lina", "EMSI", "IIR"}
                : new String[]{"Test SARL", "Informatique", "Rabat"};

            try (
                var cn = DatabaseConnection.getConnection();
                var ps = cn.prepareStatement(sql)
            ) {

                ps.setLong(1, id);

                try (var rs = ps.executeQuery()) {

                    if (!rs.next()) {
                        throw new AssertionError(
                            "Profil absent " + role
                        );
                    }

                    for (int i = 0; i < valeurs.length; i++) {

                        if (!valeurs[i].equals(rs.getString(i + 1))) {

                            throw new AssertionError(
                                "Champ incorrect " + (i + 1)
                            );
                        }
                    }
                }
            }

            System.out.println(role + " profil MySQL OK");

            // Vérification de la connexion
            var compte = new AuthService()
                    .connecter(email, mdp)
                    .orElseThrow();

            // Vérification du rôle et de l'identifiant
            if (compte.getId() != id
                    || compte.getRole() != role) {

                throw new AssertionError(
                    "Compte incorrect"
                );
            }

            System.out.println(role + " connexion OK");

        } finally {

            // Suppression du compte de test uniquement
            try (
                var cn = DatabaseConnection.getConnection();
                var ps = cn.prepareStatement(
                    "DELETE FROM utilisateurs "
                    + "WHERE id = ? AND email = ?"
                )
            ) {

                ps.setLong(1, id);
                ps.setString(2, email);

                if (ps.executeUpdate() != 1) {

                    throw new AssertionError(
                        "Nettoyage à vérifier"
                    );
                }
            }

            System.out.println(
                role + " compte test supprimé"
            );
        }
    }
}