package com.error404.bondhunet.config;

/** Names shared by the session, cookies and request attributes. */
public final class SessionKeys {

    /** HttpSession attribute holding the logged-in user's id. */
    public static final String USER_ID = "uid";

    /** Cookie that remembers the theme for guests and avoids a flash of the wrong theme. */
    public static final String THEME_COOKIE = "bn_theme";

    private SessionKeys() {
    }
}
