package com.error404.bondhunet.config;

/** Names shared by the session, cookies and request attributes. */
public final class SessionKeys {

    /** HttpSession attribute holding the logged-in user's id. */
    public static final String USER_ID = "uid";

    /** Cookie that remembers the theme for guests and avoids a flash of the wrong theme. */
    public static final String THEME_COOKIE = "bn_theme";

    /** Forgot password: the user whose code was accepted, and until when (epoch millis) they may set a new password. */
    public static final String RESET_USER_ID = "resetUid";
    public static final String RESET_UNTIL = "resetUntil";

    /** Set with the two above when the admin reset the password: after the new one, the user is logged in. */
    public static final String RESET_FORCED = "resetForced";

    /** A new resume token for this browser, handed out once by /api/heartbeat (failover login). */
    public static final String RESUME_FRESH = "resumeFresh";

    /** Hash of this session's resume token, revoked on logout. */
    public static final String RESUME_HASH = "resumeHash";

    /** Hash of the token used to move here from another laptop; revoked once the login finishes. */
    public static final String RESUME_USED = "resumeUsed";

    /** Wrong campus-code tries in this sign-up or login; too many and the user must start again. */
    public static final String CAMPUS_TRIES = "campusTries";

    /** One-time message for the login page: why the admin blocked the account that was just logged out. */
    public static final String BLOCKED_REASON = "blockedReason";

    /** HttpSession attribute holding this session's CSRF token. */
    public static final String CSRF_TOKEN = "csrf";

    /** Hidden form field and HTTP header that carry the CSRF token back to the server. */
    public static final String CSRF_PARAM = "_csrf";
    public static final String CSRF_HEADER = "X-CSRF-Token";

    private SessionKeys() {
    }
}
