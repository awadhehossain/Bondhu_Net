package com.error404.bondhunet.entity;

public enum Theme {
    DARK,
    LIGHT;

    /** Lower-case value used in the HTML data-theme attribute and the theme cookie. */
    public String css() {
        return name().toLowerCase();
    }

    public static Theme parse(String value) {
        if (value != null && value.trim().equalsIgnoreCase("light")) {
            return LIGHT;
        }
        return DARK;
    }
}
