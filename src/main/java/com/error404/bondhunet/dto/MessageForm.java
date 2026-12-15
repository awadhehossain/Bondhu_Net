package com.error404.bondhunet.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public class MessageForm {

    @NotNull
    private Long channelId;

    @NotBlank(message = "Type a message first.")
    @Size(max = 2000, message = "Messages can be up to 2000 characters.")
    private String content;

    /** Ticked by a Teacher, CR (own channels) or Admin to send the message as an official notice. */
    private boolean notice;

    public Long getChannelId() { return channelId; }
    public void setChannelId(Long channelId) { this.channelId = channelId; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public boolean isNotice() { return notice; }
    public void setNotice(boolean notice) { this.notice = notice; }
}
