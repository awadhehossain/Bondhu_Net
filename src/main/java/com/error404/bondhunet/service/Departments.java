package com.error404.bondhunet.service;

import java.util.List;

/** Departments a person can choose at sign-up and on their profile. */
public final class Departments {

    public static final List<String> ALL =
            List.of("CSE", "EEE", "Civil", "BBA", "Economics", "Pharmacy", "English", "Other");

    private Departments() {
    }

    /** True for a department in the list, or the one the person already has (e.g. "Admin"). */
    public static boolean isAllowed(String department, String current) {
        return department != null && (ALL.contains(department) || department.equals(current));
    }
}
