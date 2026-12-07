package com.buddyapps.virtualcinema;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Invitation-code format rules and helpers. */
final class Rooms {
    static final int CODE_LEN = 6;
    /** No 0/O/1/I to keep codes easy to read aloud. */
    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom RNG = new SecureRandom();
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9]{4,8}$");
    private static final Pattern HOSTPORT =
            Pattern.compile("^([A-Za-z0-9._\\-]+):(\\d{2,5})$");

    private Rooms() {}

    static String newCode() {
        StringBuilder sb = new StringBuilder(CODE_LEN);
        for (int i = 0; i < CODE_LEN; i++) sb.append(ALPHABET[RNG.nextInt(ALPHABET.length)]);
        return sb.toString();
    }

    static String normalize(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toUpperCase(Locale.US).replace(" ", "").replace("-", "");
        return s;
    }

    static boolean isValid(String code) {
        if (code == null) return false;
        return CODE.matcher(code).matches() || HOSTPORT.matcher(code).matches();
    }

    /** "192.168.1.7:47555" style addresses are used for same-network play. */
    static boolean isDirectAddress(String code) {
        return code != null && HOSTPORT.matcher(code).matches();
    }

    static String hostOf(String direct) {
        Matcher m = HOSTPORT.matcher(direct);
        return m.matches() ? m.group(1) : "";
    }

    static int portOf(String direct) {
        Matcher m = HOSTPORT.matcher(direct);
        if (!m.matches()) return 0;
        try {
            return Integer.parseInt(m.group(2));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
