package ma.emsi.internova.util;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

public final class PasswordUtil {

    private static final SecureRandom RANDOM = new SecureRandom();

    private PasswordUtil() {
    }

    // Génération d'un sel aléatoire
    public static String generateSalt() {

        byte[] salt = new byte[16];

        RANDOM.nextBytes(salt);

        return Base64.getEncoder().encodeToString(salt);
    }

    // Hachage du mot de passe
    public static String hashPassword(
            char[] password, String salt)
            throws GeneralSecurityException {

        if (password == null || password.length == 0) {
            throw new IllegalArgumentException(
                "Mot de passe vide"
            );
        }

        byte[] bytes = Base64.getDecoder().decode(salt);

        if (bytes.length != 16) {
            throw new IllegalArgumentException(
                "Sel invalide"
            );
        }

        PBEKeySpec spec = new PBEKeySpec(
            password, bytes, 600_000, 256
        );

        try {
            byte[] hash = SecretKeyFactory
                    .getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();

            return Base64.getEncoder()
                    .encodeToString(hash);

        } finally {
            spec.clearPassword();
        }
    }

    // Vérification du mot de passe
    public static boolean verifyPassword(
            char[] password,
            String salt,
            String expected)
            throws GeneralSecurityException {

        if (password == null
                || password.length == 0
                || salt == null
                || expected == null) {
            return false;
        }

        try {
            var decoder = Base64.getDecoder();

            return MessageDigest.isEqual(
                decoder.decode(expected),
                decoder.decode(hashPassword(password, salt))
            );

        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}