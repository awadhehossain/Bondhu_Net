package com.error404.bondhunet.dto;

import com.error404.bondhunet.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class RegisterForm {

    @NotBlank(message = "Please enter your full name.")
    @Size(min = 2, max = 100, message = "Name must be 2 to 100 characters.")
    private String fullName;

    /** Must be a university address; the domain is checked in AuthController. */
    @NotBlank(message = "Please enter your university email.")
    @Email(message = "That doesn't look like an email address.")
    @Size(max = 150, message = "Email can be up to 150 characters.")
    private String email;

    /** Bangladeshi mobile number; checked and normalized in AuthController. Codes go here by SMS. */
    @NotBlank(message = "Please enter your mobile number.")
    @Size(max = 20, message = "That doesn't look like a mobile number.")
    private String phone;

    @NotBlank(message = "Please enter your student or staff ID.")
    @Pattern(regexp = "^[A-Za-z0-9-]{3,20}$",
            message = "Use 3 to 20 letters, digits or dashes, e.g. 011221234.")
    private String studentId;

    @NotBlank(message = "Please choose your department.")
    private String department;

    @NotBlank(message = "Please enter your batch, e.g. 221.")
    @Pattern(regexp = "^[0-9]{2,4}$", message = "Batch is 2 to 4 digits, e.g. 221.")
    private String batch;

    @NotNull(message = "Please choose a role.")
    private Role role = Role.STUDENT;

    @NotBlank(message = "Please choose a password.")
    @Size(min = 8, max = 64, message = "Password must be at least 8 characters.")
    private String password;

    @NotBlank(message = "Please type the password again.")
    private String confirmPassword;

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getStudentId() { return studentId; }
    public void setStudentId(String studentId) { this.studentId = studentId; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public String getBatch() { return batch; }
    public void setBatch(String batch) { this.batch = batch; }

    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public String getConfirmPassword() { return confirmPassword; }
    public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
}
