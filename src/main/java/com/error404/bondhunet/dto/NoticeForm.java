package com.error404.bondhunet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Official notice form (Teacher, CR in own channels, Admin). */
public class NoticeForm {

    @NotNull(message = "Choose a channel.")
    private Long channelId;

    @NotBlank(message = "Write the notice first.")
    @Size(max = 2000, message = "Notices can be up to 2000 characters.")
    private String content;

    public Long getChannelId() { return channelId; }
    public void setChannelId(Long channelId) { this.channelId = channelId; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}
