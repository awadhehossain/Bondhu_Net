package com.error404.bondhunet.dto;

import com.error404.bondhunet.entity.User;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The parts of a profile a person can change themselves (an admin can change them for anyone). */
public class ProfileForm {

    @NotBlank(message = "Please enter your full name.")
    @Size(min = 2, max = 100, message = "Name must be 2 to 100 characters.")
    private String fullName;

    @NotBlank(message = "Please choose a department.")
    private String department;

    @NotBlank(message = "Please enter the batch, e.g. 221.")
    @Pattern(regexp = "^[0-9]{2,4}$", message = "Batch is 2 to 4 digits, e.g. 221.")
    private String batch;

    @Size(max = 160, message = "Keep it under 160 characters.")
    private String bio;

    public static ProfileForm of(User user) {
        ProfileForm form = new ProfileForm();
        form.setFullName(user.getFullName());
        form.setDepartment(user.getDepartment());
        form.setBatch(user.getBatch());
        form.setBio(user.getBio());
        return form;
    }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getDepartment() { return department; }
    public void setDepartment(String department) { this.department = department; }

    public String getBatch() { return batch; }
    public void setBatch(String batch) { this.batch = batch; }

    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
}
