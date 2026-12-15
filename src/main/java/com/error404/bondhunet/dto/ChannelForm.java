package com.error404.bondhunet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** New channel form (Teacher, CR and Admin). */
public class ChannelForm {

    @NotBlank(message = "Give the channel a name.")
    @Pattern(regexp = "^[a-z0-9-]{3,30}$",
            message = "Use 3 to 30 lowercase letters, digits or dashes, e.g. cse-221-lab.")
    private String name;

    @Size(max = 200, message = "Keep the description under 200 characters.")
    private String description;

    private boolean privateChannel = true;

    public String getName() { return name; }
    public void setName(String name) { this.name = name == null ? null : name.trim().toLowerCase(); }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public boolean isPrivateChannel() { return privateChannel; }
    public void setPrivateChannel(boolean privateChannel) { this.privateChannel = privateChannel; }
}
