package fr.tlne.api.auth;

import java.nio.charset.StandardCharsets;

/**
 * Règles du mot de passe. BCrypt refuse (exception) au-delà de 72 octets UTF-8 :
 * la limite porte donc sur les octets, pas sur les caractères (« é » = 2 octets).
 */
public final class PasswordPolicy {

    public static final int MIN_CHARS = 12;
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {}

    public static boolean fitsHash(String password) {
        return password != null && password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }

    public static boolean isAcceptable(String password) {
        return password != null && password.codePointCount(0, password.length()) >= MIN_CHARS && fitsHash(password);
    }
}
