package com.error404.bondhunet.dto;

import jakarta.validation.constraints.NotBlank;

public class LoginForm {

    @NotBlank(message = "Please enter your student or staff ID.")
    private String studentId;

    @NotBlank(message = "Please enter your password.")
    private String password;

    public String getStudentId() { return studentId; }
    public void setStudentId(String studentId) { this.studentId = studentId; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}
