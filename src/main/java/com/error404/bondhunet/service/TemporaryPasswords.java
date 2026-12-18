package com.error404.bondhunet.service;

import java.security.SecureRandom;

/**
 * Temporary passwords the admin reads out or writes down, e.g. "k7mq-x3pa".
 * No 0/o, 1/l/i, so they can't be misread.
 */
public final class TemporaryPasswords {

    private static final String LETTERS = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private TemporaryPasswords() {
    }

    public static String generate() {
        StringBuilder sb = new StringBuilder(9);
        for (int i = 0; i < 8; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        return sb.toString();
    }
}
