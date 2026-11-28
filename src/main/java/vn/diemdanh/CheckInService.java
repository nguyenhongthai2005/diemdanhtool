package vn.diemdanh;

import com.google.auth.oauth2.ServiceAccountCredentials;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

@Service
class CheckInService {
    private static final Logger LOG = LoggerFactory.getLogger(CheckInService.class);
    private static final String SHEETS_SCOPE = "https://www.googleapis.com/auth/spreadsheets";
    private final PreviewRoster previewRoster;
    private final AttendanceStore store;
    private final GoogleSheetsCheckIn googleSheets;
    private final Clock clock;
    private final Object rosterLock = new Object();
    private volatile RosterRead cachedRoster;

    @Autowired
    CheckInService(PreviewRoster previewRoster, AttendanceStore store, ObjectMapper json,
                   @Value("${attendance.write-mode}") String writeMode,
                   @Value("${attendance.sheet-id}") String spreadsheetId,
                   @Value("${attendance.sheet-tab}") String tab,
                   @Value("${attendance.credentials-path}") String credentialsPath) throws IOException {
        this(previewRoster, store, switch (writeMode) {
            case "demo" -> null;
            case "google" -> googleSheets(spreadsheetId, tab, credentialsPath, json);
            default -> throw new IllegalArgumentException("ATTENDANCE_WRITE_MODE phải là demo hoặc google.");
        }, Clock.systemUTC());
    }

    CheckInService(PreviewRoster previewRoster, AttendanceStore store, GoogleSheetsCheckIn googleSheets, Clock clock) {
        this.previewRoster = previewRoster;
        this.store = store;
        this.googleSheets = googleSheets;
        this.clock = clock;
    }

    boolean demoMode() {
        return googleSheets == null;
    }

    Result submit(String studentId, String fullName, AttendanceSessions.Session session,
                  UUID browserId, String approximateAddress, BooleanSupplier grantValid)
            throws IOException, InterruptedException {
        if (studentId.isBlank() || studentId.length() > 40 || fullName.isBlank() || fullName.length() > 150) {
            throw new IllegalArgumentException("Hãy nhập mã sinh viên và họ tên hợp lệ.");
        }
        var snapshot = loadRoster(false).roster();
        SheetLayout.CellMatch match;
        try {
            match = snapshot.layout().findCell(studentId, fullName, session.slot());
        } catch (IllegalArgumentException staleStudent) {
            if (demoMode()) {
                throw staleStudent;
            }
            snapshot = loadRoster(true).roster();
            match = snapshot.layout().findCell(studentId, fullName, session.slot());
        }
        if (!grantValid.getAsBoolean()) {
            return Result.EXPIRED;
        }
        String key = SheetLayout.normalize(match.student().id());
        var existing = store.findCheckIn(session.slot(), key);
        if (existing != null && existing.status() != Status.MISSING) {
            return existingResult(existing);
        }
        if (snapshot.isChecked(match.student(), match.slot())) {
            return Result.DUPLICATE;
        }
        boolean inserted = store.addBrowserCheckIn(session, browserId, match.student(), key, approximateAddress,
                clock.instant(), demoMode());
        var entry = store.findCheckIn(session.slot(), key);
        if (entry == null || entry.status() == Status.MISSING) {
            return Result.EXPIRED;
        }
        if (!inserted) {
            return existingResult(entry);
        }
        return demoMode() ? Result.RECORDED : sync(entry);
    }

    Dashboard dashboard(String slotName, boolean refresh) throws IOException, InterruptedException {
        var read = loadRoster(refresh);
        var roster = read.roster();
        var slot = roster.layout().slots().stream().filter(value -> value.name().equals(slotName))
                .findFirst().orElseThrow();
        var entries = store.checkIns(slotName).stream()
                .collect(Collectors.toMap(AttendanceStore.Entry::studentKey, entry -> entry));
        var rows = roster.layout().students().values().stream()
                .sorted(Comparator.comparingInt(SheetLayout.Student::row))
                .map(student -> {
                    var entry = entries.get(SheetLayout.normalize(student.id()));
                    if (entry != null && entry.status() != Status.MISSING) {
                        return new DashboardRow(student, entry.checkedInAt(), entry.address(), entry.status());
                    }
                    return new DashboardRow(student, null, null,
                            roster.isChecked(student, slot) ? Status.SYNCED : Status.MISSING);
                }).toList();
        return new Dashboard(rows, count(rows, Status.SYNCED), count(rows, Status.PENDING),
                count(rows, Status.REVIEW), count(rows, Status.MISSING), read.cached(), roster.source());
    }

    SheetConnection sheetConnection(boolean refresh) throws IOException, InterruptedException {
        var read = loadRoster(refresh);
        return new SheetConnection(read.roster().source(), read.roster().layout().students().size(), read.cached());
    }

    private static long count(List<DashboardRow> rows, Status status) {
        return rows.stream().filter(row -> row.status() == status).count();
    }

    private RosterRead loadRoster(boolean refresh) throws IOException, InterruptedException {
        if (demoMode()) {
            return new RosterRead(new AttendanceRoster(previewRoster.current(), Set.of(), null, Set.of()), false);
        }
        RosterRead current = cachedRoster;
        if (!refresh && current != null) {
            return current;
        }
        synchronized (rosterLock) {
            if (refresh || cachedRoster == null) {
                try {
                    // A check-in that finishes during the fetch must not be reset by that snapshot.
                    var previouslySynced = store.syncedCheckIns();
                    var live = googleSheets.loadRoster();
                    store.saveRoster(live, previouslySynced);
                    cachedRoster = new RosterRead(live, false);
                } catch (IOException unavailable) {
                    var saved = cachedRoster == null ? store.cachedRoster() : cachedRoster.roster();
                    if (saved == null) {
                        throw unavailable;
                    }
                    cachedRoster = new RosterRead(saved, true);
                }
            }
            return cachedRoster;
        }
    }

    @Scheduled(fixedDelay = 5000)
    void retryPending() {
        if (demoMode()) {
            return;
        }
        for (var entry : store.due(clock.instant())) {
            sync(entry);
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
        }
    }

    private Result sync(AttendanceStore.Entry entry) {
        String token = UUID.randomUUID().toString();
        if (!store.claim(entry.id(), token, clock.instant())) {
            return Result.PENDING;
        }
        try {
            googleSheets.markPresent(entry.studentId(), entry.fullName(), entry.slot());
            store.finish(entry.id(), token, Status.SYNCED);
            return Result.RECORDED;
        } catch (IllegalArgumentException mismatch) {
            store.finish(entry.id(), token, Status.REVIEW);
            return Result.REVIEW;
        } catch (IOException failure) {
            LOG.warn("Check-in is waiting for Google Sheets ({})", failure.getClass().getSimpleName());
            return postpone(entry, token);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return postpone(entry, token);
        }
    }

    private Result postpone(AttendanceStore.Entry entry, String token) {
        int attempts = Math.min(entry.attempts() + 1, 5);
        long delay = Math.min(60, 5L << (attempts - 1));
        store.retry(entry.id(), token, attempts, clock.instant().plusSeconds(delay));
        return Result.PENDING;
    }

    private static Result existingResult(AttendanceStore.Entry entry) {
        return switch (entry.status()) {
            case SYNCED -> Result.DUPLICATE;
            case PENDING -> Result.PENDING;
            case REVIEW -> Result.REVIEW;
            case MISSING -> throw new IllegalStateException("Missing students do not have an entry.");
        };
    }

    private static GoogleSheetsCheckIn googleSheets(String id, String tab, String credentialsPath, ObjectMapper json)
            throws IOException {
        if (!id.matches("[A-Za-z0-9_-]+") || tab.isBlank() || credentialsPath.isBlank()) {
            throw new IllegalArgumentException("Chế độ google cần ATTENDANCE_SHEET_ID, ATTENDANCE_SHEET_TAB và GOOGLE_APPLICATION_CREDENTIALS.");
        }
        try (var key = Files.newInputStream(Path.of(credentialsPath))) {
            var credentials = ServiceAccountCredentials.fromStream(key).createScoped(SHEETS_SCOPE);
            URI spreadsheet = URI.create("https://sheets.googleapis.com/v4/spreadsheets/" + id);
            return new GoogleSheetsCheckIn(spreadsheet, tab, credentials, json);
        }
    }

    @PreDestroy
    void close() {
        if (googleSheets != null) {
            googleSheets.close();
        }
    }

    enum Result {
        RECORDED, DUPLICATE, PENDING, REVIEW, EXPIRED
    }

    public enum Status {
        SYNCED, PENDING, REVIEW, MISSING
    }

    public record DashboardRow(SheetLayout.Student student, Instant checkedInAt, String address, Status status) {}

    public record Dashboard(List<DashboardRow> rows, long synced, long pending, long review, long missing,
                            boolean cachedRoster, AttendanceRoster.Source source) {
        public long received() {
            return synced + pending + review;
        }
    }

    public record SheetConnection(AttendanceRoster.Source source, int studentCount, boolean cached) {}

    private record RosterRead(AttendanceRoster roster, boolean cached) {}
}
