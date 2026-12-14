package com.error404.bondhunet.service;

/**
 * Bangladeshi mobile numbers.
 * Accepts 01712345678, 01712-345678, 8801712345678 or +8801712345678
 * and stores every one of them the same way: +8801712345678.
 */
public final class PhoneNumbers {

    private PhoneNumbers() {
    }

    /** The 11-digit local form (01XXXXXXXXX), or null when the input isn't a Bangladeshi mobile number. */
    public static String local(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.startsWith("880") && digits.length() == 13) {
            digits = "0" + digits.substring(3);
        }
        return digits.matches("01[3-9]\\d{8}") ? digits : null;
    }

    public static boolean isValid(String raw) {
        return local(raw) != null;
    }

    /** "+8801712345678", the form stored in MySQL and sent to the SMS gateway. */
    public static String normalize(String raw) {
        String local = local(raw);
        return local == null ? null : "+88" + local;
    }

    /** "+8801712345678" -> "017•••••678", for showing on the verify page. */
    public static String mask(String phone) {
        String local = local(phone);
        if (local == null) {
            return phone;
        }
        return local.substring(0, 3) + "•••••" + local.substring(8);
    }
}
