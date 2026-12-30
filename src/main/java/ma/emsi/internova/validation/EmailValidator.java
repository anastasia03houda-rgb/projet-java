package ma.emsi.internova.validation;

import java.util.regex.Pattern;

public final class EmailValidator {

    private static final Pattern LOCAL =
        Pattern.compile("[A-Za-z0-9!#$%&'*+/=?^_`{|}~.-]+");

    private static final Pattern DOMAIN = Pattern.compile(
        "([A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?[.])+[A-Za-z]{2,63}"
    );

    private EmailValidator() {
    }

    // Vérification du format de l'adresse e-mail
    public static boolean isValid(String email) {

        if (email == null) {
            return false;
        }

        String value = email.strip();

        int at = value.indexOf('@');

        if (value.length() > 254 || at < 1 || at > 64) {
            return false;
        }

        String local = value.substring(0, at);
        String domain = value.substring(at + 1);

        return !local.startsWith(".")
                && !local.endsWith(".")
                && !local.contains("..")
                && LOCAL.matcher(local).matches()
                && DOMAIN.matcher(domain).matches();
    }
}