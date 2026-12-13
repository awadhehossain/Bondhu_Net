package com.error404.bondhunet.entity;

import java.io.Serializable;
import java.util.Objects;

/** Composite primary key (user_id, channel_id) for ChannelMember. */
public class ChannelMemberId implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long userId;
    private Long channelId;

    public ChannelMemberId() {
    }

    public ChannelMemberId(Long userId, Long channelId) {
        this.userId = userId;
        this.channelId = channelId;
    }

    public Long getUserId() { return userId; }
    public Long getChannelId() { return channelId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ChannelMemberId other)) return false;
        return Objects.equals(userId, other.userId) && Objects.equals(channelId, other.channelId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, channelId);
    }
}
