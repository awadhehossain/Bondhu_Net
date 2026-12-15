package com.error404.bondhunet.service;

/** An admin action that isn't allowed, with a message that can be shown to the admin as is. */
public class AdminException extends RuntimeException {

    public AdminException(String message) {
        super(message);
    }
}
