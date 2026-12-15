package com.error404.bondhunet.entity;

/**
 * Reasons an admin chooses from when blocking an account. The chosen text (plus an optional note)
 * is saved in users.block_reason and shown to the user when they try to log in.
 */
public enum BlockReason {
    SPAM("Spam or advertising"),
    HARASSMENT("Abusive or harassing messages"),
    FAKE_IDENTITY("Fake identity or someone else's ID"),
    FALSE_NOTICES("False notices or rumours"),
    SHARED_ACCOUNT("Account shared with someone else"),
    LEFT_UNIVERSITY("No longer at the university"),
    OTHER("Other");

    /** Longest note the admin can add. */
    public static final int MAX_NOTE = 150;

    private final String label;

    BlockReason(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /**
     * The text saved and shown to the user: "Spam or advertising: posted ads in #general".
     * "Other" needs a note, because the label alone says nothing.
     */
    public static String describe(BlockReason reason, String note) {
        if (reason == null) {
            throw new IllegalArgumentException("Choose a reason for blocking.");
        }
        String cleanNote = note == null ? "" : note.trim().replaceAll("\\s+", " ");
        if (cleanNote.length() > MAX_NOTE) {
            throw new IllegalArgumentException("Keep the note under " + MAX_NOTE + " characters.");
        }
        if (reason == OTHER) {
            if (cleanNote.isEmpty()) {
                throw new IllegalArgumentException("With \"Other\", write the reason in the note.");
            }
            return cleanNote;
        }
        return cleanNote.isEmpty() ? reason.label : reason.label + ": " + cleanNote;
    }
}
