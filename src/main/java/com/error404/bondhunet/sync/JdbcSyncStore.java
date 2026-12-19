package com.error404.bondhunet.sync;

import com.error404.bondhunet.concurrency.LamportClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongConsumer;

/**
 * Sync data in MySQL, read and written with plain JDBC (SQL). It must see tombstones, which JPA
 * hides, and it runs on the DbWriter thread outside the web request transactions.
 * All of one batch is saved in one transaction: either everything or nothing.
 */
@Component
public class JdbcSyncStore implements SyncStore {

    private static final Logger log = LoggerFactory.getLogger(JdbcSyncStore.class);

    private static final String MESSAGE_COLUMNS = """
            m.message_uuid, c.name, m.author_name, m.author_batch, m.author_role, m.origin_node_id, m.type,
            m.content, m.lamport_clock, m.created_at, m.deleted, m.deleted_by_name, m.deleted_origin_node_id,
            m.deleted_lamport, m.deleted_at, m.author_uuid
            """;

    private final DataSource dataSource;
    private final LongConsumer clock;
    private final AccountSync accounts;

    @Autowired
    public JdbcSyncStore(DataSource dataSource, LamportClock lamportClock,
                         com.error404.bondhunet.network.NodeIdentity self) {
        this(dataSource, lamportClock::observe, lamportClock::tick, self.getNodeId());
    }

    /** For tests: any data source, and a callback for every Lamport time received. */
    public JdbcSyncStore(DataSource dataSource, LongConsumer clock) {
        this(dataSource, clock, () -> 0L, null);
    }

    /** tick and selfNodeId re-stamp an account here when account sync gives it a placeholder. */
    public JdbcSyncStore(DataSource dataSource, LongConsumer clock, java.util.function.LongSupplier tick,
                         String selfNodeId) {
        this.dataSource = dataSource;
        this.clock = clock;
        this.accounts = new AccountSync(clock, tick, selfNodeId);
    }

    // ---------------------------------------------------------------- reading

    @Override
    public Map<String, Long> summary() {
        String sql = """
                SELECT origin, MAX(l) FROM (
                    SELECT origin_node_id AS origin, lamport_clock AS l FROM messages
                    UNION ALL
                    SELECT deleted_origin_node_id, deleted_lamport FROM messages WHERE deleted_origin_node_id IS NOT NULL
                    UNION ALL
                    SELECT origin_node_id, lamport_clock FROM channels WHERE origin_node_id IS NOT NULL
                    UNION ALL
                    SELECT origin_node_id, lamport_clock FROM app_settings WHERE origin_node_id IS NOT NULL
                """ + AccountSync.SUMMARY_UNION + """
                ) t
                WHERE origin <> ?
                GROUP BY origin
                """;
        Map<String, Long> summary = new HashMap<>();
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, SyncIds.PLACEHOLDER_ORIGIN);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    summary.put(rs.getString(1), rs.getLong(2));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Couldn't read the sync summary: " + e.getMessage(), e);
        }
        return summary;
    }

    @Override
    public SyncBatch newerThan(Map<String, Long> peerSummary) {
        Map<String, Long> mine = summary();
        try (Connection c = dataSource.getConnection()) {
            List<SyncChannel> channels = new ArrayList<>();
            for (SyncChannel ch : allChannels(c)) {
                if (MergeRules.peerLacks(ch.originNodeId(), ch.lamport(), peerSummary)) {
                    channels.add(ch);
                }
            }
            // Only ask MySQL about laptops where we are ahead of the peer
            Map<String, SyncMessage> messages = new LinkedHashMap<>();
            for (Map.Entry<String, Long> entry : mine.entrySet()) {
                long theirMark = peerSummary == null ? 0 : peerSummary.getOrDefault(entry.getKey(), 0L);
                if (entry.getValue() <= theirMark) {
                    continue;
                }
                readMessages(c, "m.origin_node_id = ? AND m.lamport_clock > ?", entry.getKey(), theirMark, messages);
                readMessages(c, "m.deleted_origin_node_id = ? AND m.deleted_lamport > ?", entry.getKey(), theirMark, messages);
            }
            List<SyncMessage> sorted = new ArrayList<>(messages.values());
            sorted.sort(Comparator.comparingLong(SyncMessage::lamport));
            channels.sort(Comparator.comparingLong(SyncChannel::lamport));
            List<SyncSetting> settings = new ArrayList<>();
            for (SyncSetting st : allSettings(c)) {
                if (MergeRules.peerLacks(st.originNodeId(), st.lamport(), peerSummary)) {
                    settings.add(st);
                }
            }
            return new SyncBatch(channels, sorted, settings, accounts.users(c, peerSummary),
                    accounts.members(c, peerSummary), accounts.tokens(c, peerSummary));
        } catch (SQLException e) {
            throw new IllegalStateException("Couldn't read data to sync: " + e.getMessage(), e);
        }
    }

    private List<SyncChannel> allChannels(Connection c) throws SQLException {
        String sql = """
                SELECT name, description, is_private, join_code, created_at, deleted, cleared_lamport,
                       origin_node_id, lamport_clock
                FROM channels WHERE origin_node_id IS NOT NULL AND origin_node_id <> ?
                """;
        List<SyncChannel> list = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, SyncIds.PLACEHOLDER_ORIGIN);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new SyncChannel(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4),
                            millis(rs.getTimestamp(5)), rs.getBoolean(6), rs.getLong(7), rs.getString(8), rs.getLong(9)));
                }
            }
        }
        return list;
    }

    private List<SyncSetting> allSettings(Connection c) throws SQLException {
        String sql = """
                SELECT setting_key, setting_value, updated_by_name, updated_at, origin_node_id, lamport_clock
                FROM app_settings WHERE origin_node_id IS NOT NULL
                """;
        List<SyncSetting> list = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new SyncSetting(rs.getString(1), rs.getString(2), rs.getString(3),
                        millis(rs.getTimestamp(4)), rs.getString(5), rs.getLong(6)));
            }
        }
        return list;
    }

    private void readMessages(Connection c, String where, String origin, long after,
                              Map<String, SyncMessage> into) throws SQLException {
        String sql = "SELECT " + MESSAGE_COLUMNS + " FROM messages m JOIN channels c ON c.id = m.channel_id WHERE " + where;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, origin);
            ps.setLong(2, after);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long deletedLamport = rs.getLong(14);
                    Long dl = rs.wasNull() ? null : deletedLamport;
                    Timestamp deletedAt = rs.getTimestamp(15);
                    SyncMessage m = new SyncMessage(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getLong(9),
                            millis(rs.getTimestamp(10)), rs.getBoolean(11), rs.getString(12), rs.getString(13),
                            dl, deletedAt == null ? null : deletedAt.getTime(), rs.getString(16));
                    into.put(m.uuid(), m);
                }
            }
        }
    }

    // ---------------------------------------------------------------- writing (DbWriter thread only)

    @Override
    public ApplyResult apply(SyncBatch batch) {
        try (Connection c = dataSource.getConnection()) {
            boolean autoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                int channels = 0;
                int added = 0;
                int removed = 0;
                // Accounts first, so messages and memberships below can link to them
                int accountChanges = accounts.applyUsers(c, batch.users());
                List<SyncChannel> chs = new ArrayList<>(batch.channels());
                chs.sort(Comparator.comparingLong(SyncChannel::lamport));
                for (SyncChannel ch : chs) {
                    if (applyChannel(c, ch)) {
                        channels++;
                    }
                    clock.accept(ch.lamport());
                }
                accountChanges += accounts.applyMembers(c, batch.members());
                List<SyncMessage> msgs = new ArrayList<>(batch.messages());
                msgs.sort(Comparator.comparingLong(SyncMessage::lamport));
                for (SyncMessage m : msgs) {
                    switch (applyMessage(c, m)) {
                        case INSERT -> added++;
                        case INSERT_AS_DELETED, APPLY_DELETION -> removed++;
                        default -> { }
                    }
                    clock.accept(m.lamport());
                    if (m.deletedLamport() != null) {
                        clock.accept(m.deletedLamport());
                    }
                }
                int settings = 0;
                for (SyncSetting st : batch.settings()) {
                    if (applySetting(c, st)) {
                        settings++;
                    }
                    clock.accept(st.lamport());
                }
                accountChanges += accounts.applyTokens(c, batch.tokens());
                c.commit();
                return new ApplyResult(channels, added, removed, settings, accountChanges);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(autoCommit);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Couldn't save synced data: " + e.getMessage(), e);
        }
    }

    /** Last writer wins: returns true if the incoming version was saved. */
    private boolean applyChannel(Connection c, SyncChannel in) throws SQLException {
        Long id = null;
        long localLamport = 0;
        String localOrigin = null;
        long localCleared = 0;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, lamport_clock, origin_node_id, cleared_lamport FROM channels WHERE name = ? FOR UPDATE")) {
            ps.setString(1, in.name());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    id = rs.getLong(1);
                    localLamport = rs.getLong(2);
                    localOrigin = rs.getString(3);
                    localCleared = rs.getLong(4);
                }
            }
        }
        String joinCode = in.privateChannel() && !in.deleted() ? freeJoinCode(c, in.joinCode(), in.name()) : null;

        if (id == null) {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO channels (name, description, is_private, join_code, created_by, created_at,
                                          deleted, origin_node_id, lamport_clock, cleared_lamport)
                    VALUES (?, ?, ?, ?, NULL, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, in.name());
                ps.setString(2, in.description());
                ps.setBoolean(3, in.privateChannel());
                ps.setString(4, joinCode);
                ps.setTimestamp(5, new Timestamp(in.createdAt() > 0 ? in.createdAt() : System.currentTimeMillis()));
                ps.setBoolean(6, in.deleted());
                ps.setString(7, in.originNodeId());
                ps.setLong(8, in.lamport());
                ps.setLong(9, in.clearedLamport());
                ps.executeUpdate();
            }
            return true;
        }
        if (!MergeRules.channelWins(in.lamport(), in.originNodeId(), localLamport, localOrigin)) {
            return false;
        }
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE channels SET description = ?, is_private = ?, join_code = ?, deleted = ?,
                       origin_node_id = ?, lamport_clock = ?, cleared_lamport = GREATEST(cleared_lamport, ?)
                WHERE id = ?
                """)) {
            ps.setString(1, in.description());
            ps.setBoolean(2, in.privateChannel());
            ps.setString(3, joinCode);
            ps.setBoolean(4, in.deleted());
            ps.setString(5, in.originNodeId());
            ps.setLong(6, in.lamport());
            ps.setLong(7, in.clearedLamport());
            ps.setLong(8, id);
            ps.executeUpdate();
        }
        if (in.deleted() || in.clearedLamport() > localCleared) {
            // Deleted on another laptop: remove its messages here too. A deleted channel loses all of them
            // (also ones written here before we heard of the deletion); a channel that came back keeps
            // only messages written after the deletion.
            try (PreparedStatement ps = c.prepareStatement("""
                    UPDATE messages SET deleted = 1, content = '', deleted_at = NOW(), deleted_by_name = 'Admin',
                           deleted_origin_node_id = ?, deleted_lamport = ?
                    WHERE channel_id = ? AND deleted = 0 AND lamport_clock <= ?
                    """)) {
                ps.setString(1, in.originNodeId());
                ps.setLong(2, in.clearedLamport());
                ps.setLong(3, id);
                ps.setLong(4, in.deleted() ? Long.MAX_VALUE : in.clearedLamport());
                ps.executeUpdate();
            }
        }
        if (in.deleted()) {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM channel_members WHERE channel_id = ?")) {
                ps.setLong(1, id);
                ps.executeUpdate();
            }
        }
        return true;
    }

    /** Last writer wins, like channels. Only known settings with valid values are stored. */
    private boolean applySetting(Connection c, SyncSetting in) throws SQLException {
        if (!MergeRules.validSetting(in.key(), in.value())) {
            log.warn("Ignored setting {} from sync: unknown or invalid", in.key());
            return false;
        }
        boolean exists = false;
        long localLamport = 0;
        String localOrigin = null;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT lamport_clock, origin_node_id FROM app_settings WHERE setting_key = ? FOR UPDATE")) {
            ps.setString(1, in.key());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    exists = true;
                    localLamport = rs.getLong(1);
                    localOrigin = rs.getString(2);
                }
            }
        }
        if (exists && !MergeRules.channelWins(in.lamport(), in.originNodeId(), localLamport, localOrigin)) {
            return false;
        }
        String sql = exists
                ? """
                  UPDATE app_settings SET setting_value = ?, updated_by_name = ?, updated_at = ?,
                         origin_node_id = ?, lamport_clock = ? WHERE setting_key = ?
                  """
                : """
                  INSERT INTO app_settings (setting_value, updated_by_name, updated_at, origin_node_id,
                                            lamport_clock, setting_key)
                  VALUES (?, ?, ?, ?, ?, ?)
                  """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, in.value());
            ps.setString(2, in.updatedByName());
            ps.setTimestamp(3, new Timestamp(in.updatedAt() > 0 ? in.updatedAt() : System.currentTimeMillis()));
            ps.setString(4, in.originNodeId());
            ps.setLong(5, in.lamport());
            ps.setString(6, in.key());
            ps.executeUpdate();
        }
        if (in.key().equals("auth.campus_code")) {
            log.info("Campus code changed on another laptop (by {}); it is now {}", in.updatedByName(), in.value());
        } else {
            log.info("Login check changed on another laptop (by {}): {}", in.updatedByName(), in.value());
        }
        return true;
    }

    private MergeRules.MessageAction applyMessage(Connection c, SyncMessage in) throws SQLException {
        boolean exists = false;
        boolean localDeleted = false;
        try (PreparedStatement ps = c.prepareStatement("SELECT deleted FROM messages WHERE message_uuid = ?")) {
            ps.setString(1, in.uuid());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    exists = true;
                    localDeleted = rs.getBoolean(1);
                }
            }
        }
        ChannelRow channel = exists ? null : channelFor(c, in.channel());
        MergeRules.MessageAction action = MergeRules.decide(exists, localDeleted, in,
                channel != null && channel.deleted(), channel == null ? 0 : channel.clearedLamport());

        switch (action) {
            case APPLY_DELETION -> {
                try (PreparedStatement ps = c.prepareStatement("""
                        UPDATE messages SET deleted = 1, content = '', deleted_at = ?, deleted_by_name = ?,
                               deleted_origin_node_id = ?, deleted_lamport = ?
                        WHERE message_uuid = ?
                        """)) {
                    ps.setTimestamp(1, new Timestamp(in.deletedAt() != null ? in.deletedAt() : System.currentTimeMillis()));
                    ps.setString(2, in.deletedByName());
                    ps.setString(3, in.deletedOriginNodeId());
                    setLong(ps, 4, in.deletedLamport());
                    ps.setString(5, in.uuid());
                    ps.executeUpdate();
                }
            }
            case INSERT, INSERT_AS_DELETED -> insertMessage(c, in, channel, action == MergeRules.MessageAction.INSERT_AS_DELETED);
            default -> { }
        }
        return action;
    }

    private void insertMessage(Connection c, SyncMessage in, ChannelRow channel, boolean asDeleted) throws SQLException {
        String deletedBy = in.deleted() ? in.deletedByName() : asDeleted ? "Admin" : null;
        String deletedOrigin = in.deleted() ? in.deletedOriginNodeId() : asDeleted ? channel.originNodeId() : null;
        Long deletedLamport = in.deleted() ? in.deletedLamport() : asDeleted ? (Long) channel.clearedLamport() : null;
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO messages (message_uuid, channel_id, author_id, author_name, author_batch, author_role,
                                      origin_node_id, type, content, lamport_clock, signature, verified,
                                      created_at, received_at, deleted, deleted_at, deleted_by_name,
                                      deleted_origin_node_id, deleted_lamport, author_uuid)
                VALUES (?, ?, (SELECT u.id FROM users u WHERE u.user_uuid = ?), ?, ?, ?, ?, ?, ?, ?, NULL, 0, ?, NOW(),
                        ?, ?, ?, ?, ?, ?)
                """)) {
            ps.setString(1, in.uuid());
            ps.setLong(2, channel.id());
            ps.setString(3, in.authorUuid());   // links to the same account here, if it has arrived
            ps.setString(4, in.authorName());
            ps.setString(5, in.authorBatch());
            ps.setString(6, in.authorRole());
            ps.setString(7, in.originNodeId());
            ps.setString(8, in.type() == null ? "CHAT" : in.type());
            ps.setString(9, asDeleted ? "" : in.content());
            ps.setLong(10, in.lamport());
            ps.setTimestamp(11, new Timestamp(in.createdAt() > 0 ? in.createdAt() : System.currentTimeMillis()));
            ps.setBoolean(12, asDeleted);
            if (asDeleted) {
                ps.setTimestamp(13, new Timestamp(in.deletedAt() != null ? in.deletedAt() : System.currentTimeMillis()));
            } else {
                ps.setNull(13, Types.TIMESTAMP);
            }
            ps.setString(14, deletedBy);
            ps.setString(15, deletedOrigin);
            setLong(ps, 16, deletedLamport);
            ps.setString(17, in.authorUuid() != null && in.authorUuid().length() <= 36 ? in.authorUuid() : null);
            ps.executeUpdate();
        }
    }

    private record ChannelRow(long id, boolean deleted, long clearedLamport, String originNodeId) {
    }

    /** The channel by name; if this laptop has never heard of it, a public placeholder is made. */
    private ChannelRow channelFor(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, deleted, cleared_lamport, origin_node_id FROM channels WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new ChannelRow(rs.getLong(1), rs.getBoolean(2), rs.getLong(3), rs.getString(4));
                }
            }
        }
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO channels (name, description, is_private, join_code, created_by, created_at,
                                      deleted, origin_node_id, lamport_clock, cleared_lamport)
                VALUES (?, 'Shared from another laptop', 0, NULL, NULL, NOW(), 0, ?, 0, 0)
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, SyncIds.PLACEHOLDER_ORIGIN);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return new ChannelRow(keys.getLong(1), false, 0, SyncIds.PLACEHOLDER_ORIGIN);
            }
        }
    }

    /** Keeps the join code unless another channel here already uses it (very rare); then none. */
    private String freeJoinCode(Connection c, String code, String channelName) throws SQLException {
        if (code == null) {
            return null;
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM channels WHERE join_code = ? AND name <> ? AND deleted = 0")) {
            ps.setString(1, code);
            ps.setString(2, channelName);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getLong(1) > 0) {
                    log.warn("Join code of synced channel {} is already used here; the admin can give it a new one",
                            channelName);
                    return null;
                }
            }
        }
        return code;
    }

    private static void setLong(PreparedStatement ps, int index, Long value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.BIGINT);
        } else {
            ps.setLong(index, value);
        }
    }

    private static long millis(Timestamp ts) {
        return ts == null ? 0 : ts.getTime();
    }
}
