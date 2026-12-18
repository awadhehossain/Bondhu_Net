package com.error404.bondhunet.dto;

import com.error404.bondhunet.entity.OtpPurpose;
import com.error404.bondhunet.entity.Role;
import com.error404.bondhunet.entity.Theme;

import java.io.Serializable;

/**
 * Step 1 of sign-up, login, password reset or phone change is done; step 2 (the code) is still open.
 * campus = true: step 2 asks for the admin's campus code; false: for the code sent by SMS.
 * Kept in the HttpSession. For sign-up, nothing is saved in MySQL until the code is verified,
 * and the password is already a BCrypt hash here.
 */
public record PendingAuth(
        OtpPurpose purpose,
        String email,
        String phone,
        Long userId,
        String studentId,
        String fullName,
        String department,
        String batch,
        Role role,
        String passwordHash,
        Theme theme,
        String next,
        boolean campus) implements Serializable {

    public static PendingAuth register(String email, String phone, String studentId, String fullName,
                                       String department, String batch, Role role, String passwordHash,
                                       Theme theme) {
        return new PendingAuth(OtpPurpose.REGISTER, email, phone, null, studentId, fullName, department, batch,
                role, passwordHash, theme, "", false);
    }

    public static PendingAuth login(Long userId, String email, String phone, String next) {
        return new PendingAuth(OtpPurpose.LOGIN, email, phone, userId, null, null, null, null,
                null, null, null, next == null ? "" : next, false);
    }

    /** Forgot password: the code goes to the phone already on the account. */
    public static PendingAuth resetPassword(Long userId, String email, String phone) {
        return new PendingAuth(OtpPurpose.RESET_PASSWORD, email, phone, userId, null, null, null, null,
                null, null, null, "", false);
    }

    /** New mobile number: the code goes to the new number, to prove it belongs to this user. */
    public static PendingAuth changePhone(Long userId, String email, String newPhone) {
        return new PendingAuth(OtpPurpose.CHANGE_PHONE, email, newPhone, userId, null, null, null, null,
                null, null, null, "", false);
    }

    /** The same step 2, but checked against the campus code instead of an SMS code. */
    public PendingAuth withCampusCode() {
        return new PendingAuth(purpose, email, phone, userId, studentId, fullName, department, batch, role,
                passwordHash, theme, next, true);
    }

    public boolean isRegister() {
        return purpose == OtpPurpose.REGISTER;
    }
}
