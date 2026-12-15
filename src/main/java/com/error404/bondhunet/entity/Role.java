package com.error404.bondhunet.entity;

import java.util.List;

/**
 * Who a user is on BondhuNet. Each role has a fixed set of tasks (see Permissions).
 * ADMIN is never chosen at sign-up: the first admin is created by DataSeeder,
 * and only an admin can make someone else an admin.
 */
public enum Role {
    STUDENT("Student"),
    CR("Class representative"),
    TEACHER("Teacher"),
    ADMIN("Admin");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** Teacher and CR sign-ups are requests: the account can't log in until an admin approves it. */
    public boolean needsApproval() {
        return this == CR || this == TEACHER;
    }

    /** The roles a visitor may pick on the sign-up form. */
    public static List<Role> signUpChoices() {
        return List.of(STUDENT, CR, TEACHER);
    }
}
