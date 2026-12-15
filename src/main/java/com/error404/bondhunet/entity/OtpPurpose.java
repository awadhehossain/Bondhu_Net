package com.error404.bondhunet.entity;

/** Why a 6-digit code was sent. Each purpose has its own words on the verify page and in the SMS. */
public enum OtpPurpose {
    REGISTER("Sign up", "finish sign-up"),
    LOGIN("Log in", "log in"),
    RESET_PASSWORD("Reset password", "reset your password"),
    CHANGE_PHONE("New number", "confirm your new number");

    private final String stepLabel;
    private final String smsAction;

    OtpPurpose(String stepLabel, String smsAction) {
        this.stepLabel = stepLabel;
        this.smsAction = smsAction;
    }

    /** Shown on the verify page: "Step 2 of 2 · Reset password". */
    public String getStepLabel() {
        return stepLabel;
    }

    /** Used in the SMS: "Use it to reset your password." */
    public String getSmsAction() {
        return smsAction;
    }
}
