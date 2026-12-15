package com.error404.bondhunet.service;

/**
 * Thrown when a role rule (see {@link Permissions}) or an admin rule says no.
 * The message is written for the user and is shown on the page as is.
 */
public class NotAllowedException extends RuntimeException {

    public NotAllowedException(String message) {
        super(message);
    }
}
