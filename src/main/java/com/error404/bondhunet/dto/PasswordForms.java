package com.error404.bondhunet.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Small forms for passwords and the mobile number. */
public final class PasswordForms {

    private PasswordForms() {
    }

    /** Forgot password, step 1: which account. */
    public static class Forgot {
        @NotBlank(message = "Please enter your university email.")
        @Email(message = "That doesn't look like an email address.")
        private String email;

        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
    }

    /** A new password typed twice (forgot password, step 3). */
    public static class NewPassword {
        @NotBlank(message = "Please choose a password.")
        @Size(min = 8, max = 64, message = "Password must be at least 8 characters.")
        private String password;

        @NotBlank(message = "Please type the password again.")
        private String confirmPassword;

        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }

        public String getConfirmPassword() { return confirmPassword; }
        public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
    }

    /** Change password while logged in: the current one first. */
    public static class Change extends NewPassword {
        @NotBlank(message = "Please enter your current password.")
        private String currentPassword;

        public String getCurrentPassword() { return currentPassword; }
        public void setCurrentPassword(String currentPassword) { this.currentPassword = currentPassword; }
    }

    /** New mobile number; a code is sent to it before it is saved. */
    public static class Phone {
        @NotBlank(message = "Please enter the new mobile number.")
        @Size(max = 20, message = "That doesn't look like a mobile number.")
        private String phone;

        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
    }
}
