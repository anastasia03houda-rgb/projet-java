package ma.emsi.internova.service;

import java.security.GeneralSecurityException;
import java.sql.SQLException;
import java.util.Arrays;

import ma.emsi.internova.config.DatabaseConnection;
import ma.emsi.internova.dao.UtilisateurDAO;
import ma.emsi.internova.model.Utilisateur;
import ma.emsi.internova.util.PasswordUtil;
import ma.emsi.internova.validation.EmailValidator;
import ma.emsi.internova.validation.PasswordValidator;

public final class InscriptionService {

    private final UtilisateurDAO dao = new UtilisateurDAO();

    // Validation des champs obligatoires
    private String champ(String valeur, String nom, int max) {

        String texte = valeur == null ? "" : valeur.strip();

        if (texte.isEmpty() || texte.length() > max) {

            throw new IllegalArgumentException(
                nom + " obligatoire (max " + max + ")."
            );
        }

        return texte;
    }

    // Inscription d'un étudiant
    public long inscrireEtudiant(
            String email,
            String motDePasse,
            String nom,
            String prenom,
            String ecole,
            String filiere)
            throws SQLException, GeneralSecurityException {

        // Validation de l'adresse e-mail
        if (!EmailValidator.isValid(email)) {
            throw new IllegalArgumentException(
                "Adresse e-mail invalide."
            );
        }

        // Validation du mot de passe
        String erreur = PasswordValidator.getError(motDePasse);

        if (!erreur.isEmpty()) {
            throw new IllegalArgumentException(erreur);
        }

        // Validation des informations personnelles
        nom = champ(nom, "Nom", 100);
        prenom = champ(prenom, "Prénom", 100);
        ecole = champ(ecole, "École", 200);
        filiere = champ(filiere, "Filière", 150);

        // Création de l'utilisateur
        var u = new Utilisateur(
            email.strip(),
            Utilisateur.Role.ETUDIANT
        );

        // Sécurisation du mot de passe
        String sel = PasswordUtil.generateSalt();

        char[] mdp = motDePasse.toCharArray();

        String hash;

        try {
            hash = PasswordUtil.hashPassword(mdp, sel);

        } finally {
            Arrays.fill(mdp, (char) 0);
        }

        // Requête d'insertion du profil étudiant
        String sql = "INSERT INTO etudiants "
                + "(utilisateur_id, nom, prenom, ecole, filiere) "
                + "VALUES (?, ?, ?, ?, ?)";

        try (var cn = DatabaseConnection.getConnection()) {

            cn.setAutoCommit(false);

            try {

                long id = dao.creer(cn, u, hash, sel);

                try (var ps = cn.prepareStatement(sql)) {

                    ps.setLong(1, id);
                    ps.setString(2, nom);
                    ps.setString(3, prenom);
                    ps.setString(4, ecole);
                    ps.setString(5, filiere);

                    if (ps.executeUpdate() != 1) {
                        throw new SQLException(
                            "Profil non créé."
                        );
                    }
                }

                // Enregistrement définitif
                cn.commit();

                return id;

            } catch (SQLException | RuntimeException e) {

                // Annulation en cas d'erreur
                cn.rollback();

                throw e;
            }
        }
    }      // Inscription d'une entreprise
    public long inscrireEntreprise(
            String email,
            String motDePasse,
            String raisonSociale,
            String secteur,
            String ville)
            throws SQLException, GeneralSecurityException {

        // Validation de l'adresse e-mail
        if (!EmailValidator.isValid(email)) {
            throw new IllegalArgumentException(
                "Adresse e-mail invalide."
            );
        }

        // Validation du mot de passe
        String erreur = PasswordValidator.getError(motDePasse);

        if (!erreur.isEmpty()) {
            throw new IllegalArgumentException(erreur);
        }

        // Validation des informations de l'entreprise
        raisonSociale = champ(
            raisonSociale, "Raison sociale", 200
        );

        secteur = champ(secteur, "Secteur", 150);
        ville = champ(ville, "Ville", 100);

        // Création de l'utilisateur
        var u = new Utilisateur(
            email.strip(),
            Utilisateur.Role.ENTREPRISE
        );

        // Sécurisation du mot de passe
        String sel = PasswordUtil.generateSalt();

        char[] mdp = motDePasse.toCharArray();

        String hash;

        try {
            hash = PasswordUtil.hashPassword(mdp, sel);

        } finally {
            Arrays.fill(mdp, (char) 0);
        }

        // Enregistrement du profil entreprise
        String sql = "INSERT INTO entreprises "
                + "(utilisateur_id, raison_sociale, secteur, ville) "
                + "VALUES (?, ?, ?, ?)";

        try (var cn = DatabaseConnection.getConnection()) {

            cn.setAutoCommit(false);

            try {

                long id = dao.creer(cn, u, hash, sel);

                try (var ps = cn.prepareStatement(sql)) {

                    ps.setLong(1, id);
                    ps.setString(2, raisonSociale);
                    ps.setString(3, secteur);
                    ps.setString(4, ville);

                    if (ps.executeUpdate() != 1) {
                        throw new SQLException(
                            "Profil entreprise non créé."
                        );
                    }
                }

                cn.commit();

                return id;

            } catch (SQLException | RuntimeException e) {

                cn.rollback();

                throw e;
            }
        }
    }
}