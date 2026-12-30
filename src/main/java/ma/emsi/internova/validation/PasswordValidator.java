package ma.emsi.internova.validation;

public final class PasswordValidator {

    public static final int MIN_LENGTH = 15;
    public static final int MAX_LENGTH = 128;

    private PasswordValidator() {
    }

    // Retourne un message en cas d'erreur
    public static String getError(String password) {

        if (password == null || password.isBlank()) {
            return "Le mot de passe est obligatoire.";
        }

        int length = password.codePointCount(
                0, password.length()
        );

        if (length < MIN_LENGTH) {
            return "Utilisez au moins "
                    + MIN_LENGTH + " caractères.";
        }

        if (length > MAX_LENGTH) {
            return "Utilisez au maximum "
                    + MAX_LENGTH + " caractères.";
        }

        return "";
    }

    // Vérifie la validité du mot de passe
    public static boolean isValid(String password) {
        return getError(password).isEmpty();
    }
}