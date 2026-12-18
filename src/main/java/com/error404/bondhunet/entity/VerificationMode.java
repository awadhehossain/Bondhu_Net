package com.error404.bondhunet.entity;

/** How the second login step works. The admin picks one on the admin overview page. */
public enum VerificationMode {
    CAMPUS_CODE("Campus code",
            "Everyone types the same 6-digit code that the admin sets. Works with no phone, SIM or internet."),
    SMS("SMS code",
            "A new 6-digit code is texted for every sign-up and login (in dev mode it's printed in the console).");

    private final String label;
    private final String description;

    VerificationMode(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String getLabel() {
        return label;
    }

    public String getDescription() {
        return description;
    }

    /** "campus" / "sms" from application.properties, or the enum name stored in app_settings. */
    public static VerificationMode parse(String value) {
        if (value == null) {
            return CAMPUS_CODE;
        }
        String v = value.trim().toUpperCase(java.util.Locale.ROOT);
        return v.equals("SMS") ? SMS : CAMPUS_CODE;
    }
}
