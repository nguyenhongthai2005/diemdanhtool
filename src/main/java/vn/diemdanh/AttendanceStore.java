package vn.diemdanh;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

@Repository
class AttendanceStore {
    private static final RowMapper<AttendanceSessions.Session> SESSION = (row, index) ->
            new AttendanceSessions.Session(UUID.fromString(row.getString("session_id")), row.getString("slot"),
                    new Location(row.getDouble("latitude"), row.getDouble("longitude")), row.getInt("radius"),
                    readTime(row, "ends_at"), row.getString("public_origin"), readTime(row, "closed_at"));
    private static final RowMapper<Entry> CHECK_IN = (row, index) ->
            new Entry(row.getLong("check_in_id"), row.getString("slot"), row.getString("student_key"),
                    row.getString("student_id"), row.getString("full_name"), row.getString("address"),
                    readTime(row, "checked_in_at"), CheckInService.Status.valueOf(row.getString("status")),
                    row.getInt("attempts"));

    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final String scope;

    AttendanceStore(JdbcTemplate db, ObjectMapper json,
                    @Value("${attendance.write-mode}") String mode, @Value("${attendance.sheet-id}") String sheetId,
                    @Value("${attendance.sheet-tab}") String tab) {
        this.db = db;
        this.json = json;
        scope = mode.equals("google") ? "google:" + sheetId + ":" + tab : "demo";
    }

    @Transactional
    public void open(AttendanceSessions.Session session, Instant now) {
        // The scope row serializes opening two sessions for the same class.
        db.update("INSERT INTO attendance_scope (scope_key) VALUES (?) ON DUPLICATE KEY UPDATE scope_key = scope_key", scope);
        if (active(now) != null) {
            throw new IllegalArgumentException("Hãy đóng buổi đang mở trước khi mở buổi mới.");
        }
        db.update("""
                INSERT INTO attendance_session
                    (session_id, scope_key, slot, latitude, longitude, radius, public_origin, opened_at, ends_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, session.id().toString(), scope, session.slot(), session.location().latitude(),
                session.location().longitude(), session.radius(), session.publicOrigin(), utc(now), utc(session.endsAt()));
    }

    AttendanceSessions.Session active(Instant now) {
        return db.query("""
                SELECT * FROM attendance_session
                WHERE scope_key = ? AND closed_at IS NULL AND ends_at > ?
                ORDER BY opened_at DESC LIMIT 1
                """, SESSION, scope, utc(now)).stream().findFirst().orElse(null);
    }

    AttendanceSessions.Session findSession(UUID id) {
        return db.query("SELECT * FROM attendance_session WHERE scope_key = ? AND session_id = ?",
                SESSION, scope, id.toString()).stream().findFirst().orElse(null);
    }

    void close(UUID id, Instant now) {
        db.update("UPDATE attendance_session SET closed_at = ? WHERE scope_key = ? AND session_id = ? AND closed_at IS NULL",
                utc(now), scope, id.toString());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean addBrowserCheckIn(AttendanceSessions.Session session, UUID browserId, SheetLayout.Student student,
                                     String studentKey, String address, Instant now, boolean demo) {
        String sessionId = session.id().toString();
        String browser = browserId.toString();
        db.update("""
                INSERT INTO attendance_browser (session_id, browser_id) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE browser_id = browser_id
                """, sessionId, browser);
        String owner = db.queryForObject("""
                SELECT student_key FROM attendance_browser WHERE session_id = ? AND browser_id = ? FOR UPDATE
                """, String.class, sessionId, browser);
        if (owner != null && !owner.equals(studentKey)) {
            throw new IllegalArgumentException("Trình duyệt này đã dùng để điểm danh cho một MSSV khác trong buổi này.");
        }
        boolean recorded = addCheckIn(session, student, studentKey, address, now, demo);
        if (owner == null) {
            if (recorded) {
                db.update("UPDATE attendance_browser SET student_key = ? WHERE session_id = ? AND browser_id = ?",
                        studentKey, sessionId, browser);
            } else {
                db.update("DELETE FROM attendance_browser WHERE session_id = ? AND browser_id = ?", sessionId, browser);
            }
        }
        return recorded;
    }

    private boolean addCheckIn(AttendanceSessions.Session session, SheetLayout.Student student, String studentKey,
                               String address, Instant now, boolean demo) {
        var status = db.query("""
                SELECT status FROM attendance_check_in
                WHERE scope_key = ? AND slot = ? AND student_key = ? FOR UPDATE
                """, (row, index) -> row.getString(1), scope, session.slot(), studentKey).stream().findFirst();
        if (status.isPresent()) {
            if (!"MISSING".equals(status.get())) {
                return false;
            }
            return db.update("""
                    UPDATE attendance_check_in entry
                    JOIN attendance_session active_session
                        ON active_session.scope_key = entry.scope_key AND active_session.slot = entry.slot
                    SET entry.session_id = active_session.session_id, entry.student_id = ?, entry.full_name = ?,
                        entry.address = ?, entry.checked_in_at = ?, entry.status = 'PENDING', entry.attempts = 0,
                        entry.next_attempt_at = ?, entry.claim_token = NULL, entry.claim_until = NULL
                    WHERE entry.scope_key = ? AND entry.student_key = ? AND entry.status = 'MISSING'
                        AND active_session.session_id = ? AND active_session.closed_at IS NULL AND active_session.ends_at > ?
                    """, student.id(), student.fullName(), address, utc(now), utc(now), scope,
                    studentKey, session.id().toString(), utc(now)) == 1;
        }
        try {
            return db.update("""
                    INSERT INTO attendance_check_in
                        (scope_key, session_id, slot, student_key, student_id, full_name, address, checked_in_at, status, next_attempt_at)
                    SELECT scope_key, session_id, slot, ?, ?, ?, ?, ?, ?, ?
                    FROM attendance_session
                    WHERE scope_key = ? AND session_id = ? AND closed_at IS NULL AND ends_at > ?
                    """, studentKey, student.id(), student.fullName(), address, utc(now), demo ? "SYNCED" : "PENDING",
                    demo ? null : utc(now), scope, session.id().toString(), utc(now)) == 1;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    Entry findCheckIn(String slot, String studentKey) {
        return db.query("SELECT * FROM attendance_check_in WHERE scope_key = ? AND slot = ? AND student_key = ?",
                CHECK_IN, scope, slot, studentKey).stream().findFirst().orElse(null);
    }

    List<Entry> checkIns(String slot) {
        return db.query("SELECT * FROM attendance_check_in WHERE scope_key = ? AND slot = ?", CHECK_IN, scope, slot);
    }

    List<Entry> syncedCheckIns() {
        return db.query("SELECT * FROM attendance_check_in WHERE scope_key = ? AND status = 'SYNCED'",
                CHECK_IN, scope);
    }

    List<Entry> due(Instant now) {
        return db.query("""
                SELECT * FROM attendance_check_in
                WHERE scope_key = ? AND status = 'PENDING' AND next_attempt_at <= ?
                    AND (claim_until IS NULL OR claim_until <= ?)
                ORDER BY next_attempt_at, check_in_id LIMIT 20
                """, CHECK_IN, scope, utc(now), utc(now));
    }

    boolean claim(long id, String token, Instant now) {
        return db.update("""
                UPDATE attendance_check_in SET claim_token = ?, claim_until = ?
                WHERE scope_key = ? AND check_in_id = ? AND status = 'PENDING' AND next_attempt_at <= ?
                    AND (claim_until IS NULL OR claim_until <= ?)
                """, token, utc(now.plusSeconds(90)), scope, id, utc(now), utc(now)) == 1;
    }

    void finish(long id, String token, CheckInService.Status status) {
        db.update("""
                UPDATE attendance_check_in SET status = ?, next_attempt_at = NULL, claim_token = NULL, claim_until = NULL
                WHERE scope_key = ? AND check_in_id = ? AND claim_token = ?
                """, status.name(), scope, id, token);
    }

    void retry(long id, String token, int attempts, Instant nextAttempt) {
        db.update("""
                UPDATE attendance_check_in SET attempts = ?, next_attempt_at = ?, claim_token = NULL, claim_until = NULL
                WHERE scope_key = ? AND check_in_id = ? AND claim_token = ?
                """, attempts, utc(nextAttempt), scope, id, token);
    }

    @Transactional
    public void saveRoster(AttendanceRoster roster, List<Entry> previouslySynced) {
        var cleared = previouslySynced.stream()
                .filter(entry -> roster.isUnchecked(entry.studentKey(), entry.slot()))
                .map(entry -> new Object[]{scope, entry.id(), utc(entry.checkedInAt())})
                .toList();
        if (!cleared.isEmpty()) {
            db.batchUpdate("""
                    UPDATE attendance_check_in SET status = 'MISSING'
                    WHERE scope_key = ? AND check_in_id = ? AND checked_in_at = ? AND status = 'SYNCED'
                    """, cleared);
        }
        String snapshot = json.writeValueAsString(roster);
        db.update("""
                INSERT INTO attendance_roster_cache (scope_key, snapshot) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE snapshot = ?
                """, scope, snapshot, snapshot);
    }

    AttendanceRoster cachedRoster() {
        return db.query("SELECT snapshot FROM attendance_roster_cache WHERE scope_key = ?",
                (row, index) -> json.readValue(row.getString(1), AttendanceRoster.class), scope)
                .stream().findFirst().orElse(null);
    }

    private static LocalDateTime utc(Instant time) {
        return LocalDateTime.ofInstant(time, ZoneOffset.UTC);
    }

    private static Instant readTime(ResultSet row, String column) throws SQLException {
        LocalDateTime time = row.getObject(column, LocalDateTime.class);
        return time == null ? null : time.toInstant(ZoneOffset.UTC);
    }

    record Entry(long id, String slot, String studentKey, String studentId, String fullName, String address,
                 Instant checkedInAt, CheckInService.Status status, int attempts) {}
}
