package com.error404.bondhunet.service;

/**
 * University IDs. A student ID like 011221077 carries the batch in digits 4 to 6:
 * 011 | 221 | 077  ->  batch 221. Staff IDs (T1001, A0001) have no batch.
 */
public final class StudentIds {

    private StudentIds() {
    }

    /** "011221077" -> "221"; null when the ID isn't an all-digit student ID of at least 6 digits. */
    public static String batchOf(String studentId) {
        if (studentId == null) {
            return null;
        }
        String id = studentId.trim();
        if (!id.matches("\\d{6,}")) {
            return null;
        }
        return id.substring(3, 6);
    }
}
