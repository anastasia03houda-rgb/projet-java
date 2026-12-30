package ma.emsi.internova.model;

import java.time.LocalDateTime;
import java.util.Objects;

public class Utilisateur {

    // Les rôles disponibles
    public enum Role {
        ETUDIANT,
        ENTREPRISE,
        RESPONSABLE
    }

    private long id;
    private String email;
    private Role role;
    private boolean actif;
    private LocalDateTime dateCreation;

    // Constructeur par défaut
    public Utilisateur() {
        this.actif = true;
        this.dateCreation = LocalDateTime.now();
    }

    // Constructeur pour la création d'un compte
    public Utilisateur(String email, Role role) {
        this();
        setEmail(email);
        setRole(role);
    }

    // Constructeur pour les données récupérées depuis MySQL
    public Utilisateur(long id, String email, Role role,
                       boolean actif, LocalDateTime dateCreation) {

        this.id = id;
        setEmail(email);
        setRole(role);
        this.actif = actif;
        this.dateCreation = dateCreation;
    }

    // Getters et Setters

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException(
                "L'adresse e-mail est obligatoire."
            );
        }

        this.email = email.trim();
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = Objects.requireNonNull(
            role, "Le rôle est obligatoire."
        );
    }

    public boolean isActif() {
        return actif;
    }

    public void setActif(boolean actif) {
        this.actif = actif;
    }

    public LocalDateTime getDateCreation() {
        return dateCreation;
    }

    public void setDateCreation(LocalDateTime dateCreation) {
        this.dateCreation = dateCreation;
    }

    // Vérification des rôles

    public boolean isEtudiant() {
        return role == Role.ETUDIANT;
    }

    public boolean isEntreprise() {
        return role == Role.ENTREPRISE;
    }

    public boolean isResponsable() {
        return role == Role.RESPONSABLE;
    }

    // Affichage des informations non sensibles

    @Override
    public String toString() {
        return "Utilisateur{" +
                "id=" + id +
                ", role=" + role +
                ", actif=" + actif +
                ", dateCreation=" + dateCreation +
                '}';
    }
}