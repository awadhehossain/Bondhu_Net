package com.error404.bondhunet.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * Account sync, the plain-JDBC part of JdbcSyncStore: accounts (users), removed accounts (tombstones),
 * channel memberships and failover resume tokens. Runs inside the store's transaction on the
 * DbWriter thread.
 *
 * Rules:
 * - Accounts: the newest change wins (Lamport time, then node ID), like channels. A tombstone wins
 *   over everything: a removed account never comes back.
 * - Two different accounts with the same email, student ID or phone (made on two laptops before they
 *   synced): the older account keeps the value; the newer one gets a placeholder ("dup-…") on every
 *   laptop. A clash on email or student ID also blocks the newer account with a reason.
 * - Memberships are only ever added (nobody leaves a channel); they need the channel and the account.
 * - Resume tokens: newest change wins (they only go from valid to revoked).
 */
final class AccountSync {

    private static final Logger log = LoggerFactory.getLogger(AccountSync.class);

    /** Added to the store's version-vector query. */
    static final String SUMMARY_UNION = """
            UNION ALL
            SELECT origin_node_id, lamport_clock FROM users WHERE origin_node_id IS NOT NULL
            UNION ALL
            SELECT origin_node_id, lamport_clock FROM user_tombstones WHERE origin_node_id IS NOT NULL
            UNION ALL
            SELECT origin_node_id, lamport_clock FROM channel_members WHERE origin_node_id IS NOT NULL
            UNION ALL
            SELECT origin_node_id, lamport_clock FROM resume_tokens WHERE origin_node_id IS NOT NULL
            """;

    static final String DUPLICATE_REASON = "Another account with this email or student ID was made first on "
            + "another laptop. Log in with that account, or ask the admin.";

    private static final String UUID_RE = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final Set<String> ROLES = Set.of("STUDENT", "CR", "TEACHER", "ADMIN");
    private static final Set<String> THEMES = Set.of("DARK", "LIGHT");
    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private final LongConsumer observe;
    private final LongSupplier tick;
    private final String selfNodeId;

    AccountSync(LongConsumer observe, LongSupplier tick, String selfNodeId) {
        this.observe = observe;
        this.tick = tick;
        this.selfNodeId = selfNodeId;
    }

    // ================================================================ reading

    List<SyncUser> users(Connection c, Map<String, Long> peer) throws SQLException {
        List<SyncUser> out = new ArrayList<>();
        String sql = """
                SELECT user_uuid, student_id, email, phone, full_name, department, batch, role, requested_role,
                       password_hash, bio, blocked, block_reason, must_change_password, theme, created_at,
                       origin_node_id, lamport_clock
                FROM users WHERE user_uuid IS NOT NULL AND origin_node_id IS NOT NULL
                """;
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                if (!MergeRules.peerLacks(rs.getString(17), rs.getLong(18), peer)) {
                    continue;
                }
                out.add(new SyncUser(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                        rs.getString(10), rs.getString(11), rs.getBoolean(12), rs.getString(13), rs.getBoolean(14),
                        rs.getString(15), millis(rs.getTimestamp(16)), rs.getString(17), rs.getLong(18), false));
            }
        }
        String tombs = "SELECT user_uuid, origin_node_id, lamport_clock, deleted_at FROM user_tombstones "
                + "WHERE origin_node_id IS NOT NULL";
        try (PreparedStatement ps = c.prepareStatement(tombs); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                if (MergeRules.peerLacks(rs.getString(2), rs.getLong(3), peer)) {
                    out.add(SyncUser.tombstone(rs.getString(1), rs.getString(2), rs.getLong(3),
                            millis(rs.getTimestamp(4))));
                }
            }
        }
        out.sort(Comparator.comparingLong(SyncUser::lamport));
        return out;
    }

    List<SyncMember> members(Connection c, Map<String, Long> peer) throws SQLException {
        String sql = """
                SELECT ch.name, u.user_uuid, cm.joined_at, cm.origin_node_id, cm.lamport_clock
                FROM channel_members cm
                JOIN channels ch ON ch.id = cm.channel_id
                JOIN users u ON u.id = cm.user_id
                WHERE cm.origin_node_id IS NOT NULL AND ch.deleted = 0 AND u.user_uuid IS NOT NULL
                """;
        List<SyncMember> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                if (MergeRules.peerLacks(rs.getString(4), rs.getLong(5), peer)) {
                    out.add(new SyncMember(rs.getString(1), rs.getString(2), millis(rs.getTimestamp(3)),
                            rs.getString(4), rs.getLong(5)));
                }
            }
        }
        out.sort(Comparator.comparingLong(SyncMember::lamport));
        return out;
    }

    List<SyncToken> tokens(Connection c, Map<String, Long> peer) throws SQLException {
        String sql = """
                SELECT token_hash, user_uuid, created_at, expires_at, revoked, origin_node_id, lamport_clock
                FROM resume_tokens WHERE origin_node_id IS NOT NULL AND expires_at > ?
                """;
        List<SyncToken> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setTimestamp(1, new Timestamp(System.currentTimeMillis() - DAY_MS));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (MergeRules.peerLacks(rs.getString(6), rs.getLong(7), peer)) {
                        out.add(new SyncToken(rs.getString(1), rs.getString(2), millis(rs.getTimestamp(3)),
                                millis(rs.getTimestamp(4)), rs.getBoolean(5), rs.getString(6), rs.getLong(7)));
                    }
                }
            }
        }
        return out;
    }

    // ================================================================ writing

    int applyUsers(Connection c, List<SyncUser> users) throws SQLException {
        List<SyncUser> sorted = new ArrayList<>(users);
        sorted.sort(Comparator.comparingLong(SyncUser::lamport));
        int n = 0;
        for (SyncUser u : sorted) {
            if (applyUser(c, u)) {
                n++;
            }
            observe.accept(u.lamport());
        }
        return n;
    }

    int applyMembers(Connection c, List<SyncMember> members) throws SQLException {
        int n = 0;
        for (SyncMember m : members) {
            observe.accept(m.lamport());
            if (m.channel() == null || m.userUuid() == null || !m.userUuid().matches(UUID_RE)
                    || m.originNodeId() == null) {
                continue;
            }
            Long channelId = idOf(c, "SELECT id FROM channels WHERE name = ? AND deleted = 0", m.channel());
            Long userId = idOf(c, "SELECT id FROM users WHERE user_uuid = ?", m.userUuid());
            if (channelId == null || userId == null) {
                continue; // the channel was deleted or the account removed here
            }
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT IGNORE INTO channel_members (user_id, channel_id, joined_at, origin_node_id, lamport_clock)
                    VALUES (?, ?, ?, ?, ?)
                    """)) {
                ps.setLong(1, userId);
                ps.setLong(2, channelId);
                ps.setTimestamp(3, new Timestamp(m.joinedAt() > 0 ? m.joinedAt() : System.currentTimeMillis()));
                ps.setString(4, m.originNodeId());
                ps.setLong(5, m.lamport());
                n += ps.executeUpdate();
            }
        }
        return n;
    }

    int applyTokens(Connection c, List<SyncToken> tokens) throws SQLException {
        int n = 0;
        for (SyncToken t : tokens) {
            observe.accept(t.lamport());
            if (t.tokenHash() == null || !t.tokenHash().matches("[0-9a-f]{64}") || t.userUuid() == null
                    || !t.userUuid().matches(UUID_RE) || t.originNodeId() == null) {
                continue;
            }
            String localOrigin = null;
            long localLamport = 0;
            boolean exists = false;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT origin_node_id, lamport_clock FROM resume_tokens WHERE token_hash = ? FOR UPDATE")) {
                ps.setString(1, t.tokenHash());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        exists = true;
                        localOrigin = rs.getString(1);
                        localLamport = rs.getLong(2);
                    }
                }
            }
            if (exists && !MergeRules.channelWins(t.lamport(), t.originNodeId(), localLamport, localOrigin)) {
                continue;
            }
            String sql = exists
                    ? """
                      UPDATE resume_tokens SET user_uuid = ?, created_at = ?, expires_at = ?, revoked = ?,
                             origin_node_id = ?, lamport_clock = ? WHERE token_hash = ?
                      """
                    : """
                      INSERT INTO resume_tokens (user_uuid, created_at, expires_at, revoked, origin_node_id,
                                                 lamport_clock, token_hash)
                      VALUES (?, ?, ?, ?, ?, ?, ?)
                      """;
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, t.userUuid());
                ps.setTimestamp(2, new Timestamp(t.createdAt() > 0 ? t.createdAt() : System.currentTimeMillis()));
                ps.setTimestamp(3, new Timestamp(t.expiresAt()));
                ps.setBoolean(4, t.revoked());
                ps.setString(5, t.originNodeId());
                ps.setLong(6, t.lamport());
                ps.setString(7, t.tokenHash());
                n += ps.executeUpdate();
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- one account

    private record Local(long id, String uuid, String origin, long lamport, long createdAt) {
    }

    private boolean applyUser(Connection c, SyncUser in) throws SQLException {
        if (in.uuid() == null || !in.uuid().matches(UUID_RE) || in.originNodeId() == null) {
            return false;
        }
        Local tomb = tombstone(c, in.uuid());
        if (in.deleted()) {
            return applyTombstone(c, in, tomb);
        }
        if (tomb != null) {
            return false; // removed accounts stay removed
        }
        if (!valid(in)) {
            log.warn("Ignored account {} from sync: missing or too long fields", in.uuid());
            return false;
        }
        Local local = local(c, "user_uuid = ?", true, in.uuid());
        if (local != null && !MergeRules.channelWins(in.lamport(), in.originNodeId(), local.lamport(), local.origin())) {
            return false;
        }
        SyncUser fixed = resolveClashes(c, in);
        long id;
        if (local == null) {
            id = insert(c, fixed);
        } else {
            id = local.id();
            update(c, fixed, id);
        }
        // Messages that arrived before the account now link to it (own-message removal works here too)
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE messages SET author_id = ? WHERE author_uuid = ? AND author_id IS NULL")) {
            ps.setLong(1, id);
            ps.setString(2, in.uuid());
            ps.executeUpdate();
        }
        return true;
    }

    /** The older account keeps an email / student ID / phone; the newer one gets a placeholder. */
    private SyncUser resolveClashes(Connection c, SyncUser in) throws SQLException {
        SyncUser out = in;
        String[][] fields = {{"email", in.email()}, {"student_id", in.studentId()}, {"phone", in.phone()}};
        for (String[] field : fields) {
            String column = field[0];
            Local other = local(c, column + " = ? AND (user_uuid IS NULL OR user_uuid <> ?)", true,
                    field[1], in.uuid());
            if (other == null) {
                continue;
            }
            boolean incomingOlder = in.createdAt() < other.createdAt()
                    || (in.createdAt() == other.createdAt() && in.uuid().compareTo(String.valueOf(other.uuid())) < 0);
            if (incomingOlder) {
                markLocalDuplicate(c, other, column);
            } else {
                out = duplicate(out, column);
            }
        }
        return out;
    }

    private void markLocalDuplicate(Connection c, Local other, String column) throws SQLException {
        String key = other.uuid() != null ? other.uuid() : "00000000-0000-0000-0000-" + String.format("%012d", other.id());
        boolean block = !column.equals("phone");
        String value = column.equals("email") ? dupEmail(key) : dupShort(key);
        String sql = "UPDATE users SET " + column + " = ?"
                + (block ? ", blocked = 1, block_reason = ?" : "")
                + (selfNodeId != null ? ", origin_node_id = ?, lamport_clock = ?" : "")
                + " WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, value);
            if (block) {
                ps.setString(i++, DUPLICATE_REASON);
            }
            if (selfNodeId != null) {
                ps.setString(i++, selfNodeId);
                ps.setLong(i++, tick.getAsLong());
            }
            ps.setLong(i, other.id());
            ps.executeUpdate();
        }
        log.warn("Two accounts used the same {}; the newer one (here) got a placeholder", column);
    }

    static SyncUser duplicate(SyncUser u, String column) {
        boolean block = !column.equals("phone");
        return new SyncUser(u.uuid(),
                column.equals("student_id") ? dupShort(u.uuid()) : u.studentId(),
                column.equals("email") ? dupEmail(u.uuid()) : u.email(),
                column.equals("phone") ? dupShort(u.uuid()) : u.phone(),
                u.fullName(), u.department(), u.batch(), u.role(), u.requestedRole(), u.passwordHash(), u.bio(),
                block || u.blocked(), block ? DUPLICATE_REASON : u.blockReason(), u.mustChangePassword(), u.theme(),
                u.createdAt(), u.originNodeId(), u.lamport(), false);
    }

    static String dupEmail(String uuid) {
        return "dup-" + uuid + "@conflict.invalid";
    }

    static String dupShort(String uuid) {
        return "dup-" + uuid.replace("-", "").substring(0, 12);
    }

    static boolean valid(SyncUser u) {
        return fits(u.email(), 150, true) && fits(u.studentId(), 20, true) && fits(u.phone(), 20, true)
                && fits(u.fullName(), 100, true) && fits(u.passwordHash(), 100, true)
                && fits(u.department(), 50, false) && fits(u.batch(), 10, false) && fits(u.bio(), 160, false)
                && fits(u.blockReason(), 200, false)
                && u.role() != null && ROLES.contains(u.role())
                && (u.requestedRole() == null || ROLES.contains(u.requestedRole()))
                && (u.theme() == null || THEMES.contains(u.theme()));
    }

    private static boolean fits(String value, int max, boolean required) {
        return value == null ? !required : !value.isBlank() && value.length() <= max;
    }

    private long insert(Connection c, SyncUser u) throws SQLException {
        String sql = """
                INSERT INTO users (student_id, email, phone, full_name, department, batch, role, requested_role,
                                   password_hash, bio, blocked, block_reason, must_change_password, theme,
                                   created_at, origin_node_id, lamport_clock, user_uuid)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindUser(ps, u);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }
        }
        Long id = idOf(c, "SELECT id FROM users WHERE user_uuid = ?", u.uuid());
        if (id == null) {
            throw new SQLException("Account " + u.uuid() + " was not saved");
        }
        return id;
    }

    private void update(Connection c, SyncUser u, long id) throws SQLException {
        String sql = """
                UPDATE users SET student_id = ?, email = ?, phone = ?, full_name = ?, department = ?, batch = ?,
                                 role = ?, requested_role = ?, password_hash = ?, bio = ?, blocked = ?,
                                 block_reason = ?, must_change_password = ?, theme = ?, created_at = ?,
                                 origin_node_id = ?, lamport_clock = ?, user_uuid = ?
                WHERE id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bindUser(ps, u);
            ps.setLong(19, id);
            ps.executeUpdate();
        }
    }

    private static void bindUser(PreparedStatement ps, SyncUser u) throws SQLException {
        ps.setString(1, u.studentId());
        ps.setString(2, u.email());
        ps.setString(3, u.phone());
        ps.setString(4, u.fullName());
        ps.setString(5, u.department());
        ps.setString(6, u.batch());
        ps.setString(7, u.role());
        if (u.requestedRole() == null) {
            ps.setNull(8, Types.VARCHAR);
        } else {
            ps.setString(8, u.requestedRole());
        }
        ps.setString(9, u.passwordHash());
        ps.setString(10, u.bio());
        ps.setBoolean(11, u.blocked());
        ps.setString(12, u.blockReason());
        ps.setBoolean(13, u.mustChangePassword());
        ps.setString(14, u.theme() == null ? "DARK" : u.theme());
        ps.setTimestamp(15, new Timestamp(u.createdAt() > 0 ? u.createdAt() : System.currentTimeMillis()));
        ps.setString(16, u.originNodeId());
        ps.setLong(17, u.lamport());
        ps.setString(18, u.uuid());
    }

    private boolean applyTombstone(Connection c, SyncUser in, Local tomb) throws SQLException {
        if (tomb != null && !MergeRules.channelWins(in.lamport(), in.originNodeId(), tomb.lamport(), tomb.origin())) {
            return false;
        }
        String upsert = tomb == null
                ? "INSERT INTO user_tombstones (deleted_at, origin_node_id, lamport_clock, user_uuid) VALUES (?, ?, ?, ?)"
                : "UPDATE user_tombstones SET deleted_at = ?, origin_node_id = ?, lamport_clock = ? WHERE user_uuid = ?";
        try (PreparedStatement ps = c.prepareStatement(upsert)) {
            ps.setTimestamp(1, new Timestamp(in.createdAt() > 0 ? in.createdAt() : System.currentTimeMillis()));
            ps.setString(2, in.originNodeId());
            ps.setLong(3, in.lamport());
            ps.setString(4, in.uuid());
            ps.executeUpdate();
        }
        exec(c, "UPDATE resume_tokens SET revoked = 1 WHERE user_uuid = ?", in.uuid());
        Long id = idOf(c, "SELECT id FROM users WHERE user_uuid = ?", in.uuid());
        if (id == null) {
            return true;
        }
        // Same steps as AdminService.reject on the laptop where the admin removed it
        exec(c, "UPDATE messages SET author_id = NULL WHERE author_id = ?", id);
        exec(c, "DELETE FROM channel_members WHERE user_id = ?", id);
        exec(c, "UPDATE channels SET created_by = NULL WHERE created_by = ?", id);
        try {
            exec(c, "DELETE FROM users WHERE id = ?", id);
        } catch (SQLException e) {
            // Still referenced (e.g. by the audit log): keep the row but free its email, ID and phone
            log.warn("Removed account {} is still referenced here, so it is blocked instead", in.uuid());
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET email = ?, student_id = ?, phone = ?, blocked = 1, block_reason = ? WHERE id = ?")) {
                ps.setString(1, dupEmail(in.uuid()));
                ps.setString(2, dupShort(in.uuid()));
                ps.setString(3, dupShort(in.uuid()));
                ps.setString(4, "This account was removed by an admin.");
                ps.setLong(5, id);
                ps.executeUpdate();
            }
        }
        return true;
    }

    // ---------------------------------------------------------------- helpers

    private Local tombstone(Connection c, String uuid) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT origin_node_id, lamport_clock FROM user_tombstones WHERE user_uuid = ? FOR UPDATE")) {
            ps.setString(1, uuid);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Local(0, uuid, rs.getString(1), rs.getLong(2), 0) : null;
            }
        }
    }

    /** where uses only fixed column names; every value is a parameter. */
    private Local local(Connection c, String where, boolean forUpdate, String... values) throws SQLException {
        String sql = "SELECT id, user_uuid, origin_node_id, lamport_clock, created_at FROM users WHERE " + where
                + " LIMIT 1" + (forUpdate ? " FOR UPDATE" : "");
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                ps.setString(i + 1, values[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new Local(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                        millis(rs.getTimestamp(5)));
            }
        }
    }

    private static Long idOf(Connection c, String sql, String value) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : null;
            }
        }
    }

    private static void exec(Connection c, String sql, Object value) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, value);
            ps.executeUpdate();
        }
    }

    private static long millis(Timestamp t) {
        return t == null ? 0 : t.getTime();
    }
}
