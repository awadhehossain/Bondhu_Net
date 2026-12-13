package com.error404.bondhunet.entity;

public enum Role {
    STUDENT("Student"),
    CR("Class representative"),
    TEACHER("Teacher");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** CRs and teachers may post official notices (Phase 4). */
    public boolean canPostNotices() {
        return this == CR || this == TEACHER;
    }
}
