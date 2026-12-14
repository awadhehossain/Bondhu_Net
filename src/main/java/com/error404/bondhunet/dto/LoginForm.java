package com.error404.bondhunet.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public class LoginForm {

    @NotBlank(message = "Please enter your university email.")
    @Email(message = "That doesn't look like an email address.")
    private String email;

    @NotBlank(message = "Please enter your password.")
    private String password;

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}
