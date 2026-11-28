package vn.diemdanh;

import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GoogleSheetsCheckInTest {
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicInteger updates = new AtomicInteger();
    private final AtomicInteger failedWritesRemaining = new AtomicInteger();
    private final AtomicInteger failedReadsRemaining = new AtomicInteger();
    private final AtomicReference<String> value = new AtomicReference<>("false");
    private final AtomicReference<String> updatedPath = new AtomicReference<>();
    private final AtomicReference<String> updatedBody = new AtomicReference<>();
    private final AtomicReference<String> readQuery = new AtomicReference<>();
    private final AtomicReference<String> spreadsheetTitle = new AtomicReference<>("Danh sách lớp");
    private HttpServer server;
    private GoogleSheetsCheckIn sheets;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v4/spreadsheets/sample", this::serve);
        server.start();
        URI endpoint = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/v4/spreadsheets/sample");
        var token = new AccessToken("local-test-token", Date.from(Instant.now().plusSeconds(3600)));
        sheets = new GoogleSheetsCheckIn(endpoint, "Trang tính1", GoogleCredentials.create(token), json);
    }

    @AfterEach
    void stop() {
        sheets.close();
        server.stop(0);
    }

    @Test
    void updatesExactlyOneBooleanCellAndReturnsDuplicateOnRetry() throws Exception {
        assertTrue(sheets.markPresent("001", "Sinh viên Mẫu", "Slot3"));
        assertFalse(sheets.markPresent("001", "Sinh viên Mẫu", "Slot3"));
        assertEquals(1, updates.get());
        assertTrue(readQuery.get().contains("fields=sheets(data(rowData(values(formattedValue,userEnteredValue))))"));
        assertEquals("/v4/spreadsheets/sample/values/'Trang tính1'!E2", updatedPath.get());
        assertTrue(json.readTree(updatedBody.get()).at("/values/0/0").isBoolean());
        assertTrue(json.readTree(updatedBody.get()).at("/values/0/0").asBoolean());
    }

    @Test
    void neverWritesForUnmatchedStudentsOrFormulaCells() {
        assertThrows(IllegalArgumentException.class, () -> sheets.markPresent("001", "Sai tên", "Slot3"));
        value.set("formula");
        assertThrows(IOException.class, () -> sheets.markPresent("001", "Sinh viên Mẫu", "Slot3"));
        assertEquals(0, updates.get());
    }

    @Test
    void springLoadsTheVietnameseTabNameIntact() throws IOException {
        var properties = new PropertiesPropertySourceLoader()
                .load("app", new ClassPathResource("application.properties")).getFirst();
        assertEquals("${ATTENDANCE_SHEET_TAB:Trang tính1}", properties.getProperty("attendance.sheet-tab"));
    }

    @Test
    void dashboardShowsPreexistingAttendanceFromTheSheet() throws Exception {
        value.set("true");
        var roster = sheets.loadRoster();
        var match = roster.layout().findCell("001", "Sinh viên Mẫu", "Slot3");
        assertTrue(roster.isChecked(match.student(), match.slot()));
        assertEquals(0, updates.get());
    }

    @Test
    void rosterReadsTheLatestFileTitleWithoutChangingTheTabLink() throws Exception {
        var before = sheets.loadRoster().source();
        spreadsheetTitle.set("diem danh c2");
        var after = sheets.loadRoster().source();
        assertEquals("Danh sách lớp", before.fileTitle());
        assertEquals("diem danh c2", after.fileTitle());
        assertEquals("Trang tính1", after.tabTitle());
        assertEquals("https://docs.google.com/spreadsheets/d/sample/edit?gid=0", after.url());
        assertEquals(before.url(), after.url());
    }

    @Test
    void dashboardRetainsTimeAndPlaceWhileAFailedWriteRetriesAfterRestart() throws Exception {
        var db = testDatabase();
        String sheetId = UUID.randomUUID().toString();
        var store = new AttendanceStore(db, json, "google", sheetId, "Test");
        var time = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var service = new CheckInService(new PreviewRoster(""), store, sheets, Clock.fixed(time, ZoneOffset.UTC));
        var position = new Location(15.968447, 108.260450);
        var session = new AttendanceSessions(store).open("Slot3", position, 150, 10, "");
        String address = new ApproximateAddress().describe(position, 10);
        UUID browserId = UUID.randomUUID();
        failedWritesRemaining.set(1);
        assertEquals(CheckInService.Result.PENDING, service.submit("001", "Sinh viên Mẫu", session, browserId, address, () -> true));
        assertEquals(CheckInService.Result.PENDING, service.submit("001", "Sinh viên Mẫu", session, browserId, address, () -> true));
        assertEquals(1, updates.get());
        var pending = service.dashboard("Slot3", false);
        assertEquals(1, pending.pending());
        assertEquals(time, pending.rows().getFirst().checkedInAt());
        assertEquals("Gần Tòa Gamma · Đại học FPT Đà Nẵng", pending.rows().getFirst().address());

        var resumedStore = new AttendanceStore(db, json, "google", sheetId, "Test");
        assertEquals(session.id(), new AttendanceSessions(resumedStore).active().id());
        var resumed = new CheckInService(new PreviewRoster(""), resumedStore, sheets,
                Clock.fixed(time.plusSeconds(6), ZoneOffset.UTC));
        failedReadsRemaining.set(1);
        var afterRestart = resumed.dashboard("Slot3", false);
        assertTrue(afterRestart.cachedRoster());
        assertEquals(1, afterRestart.pending());
        resumed.retryPending();
        var synced = resumed.dashboard("Slot3", true);
        assertEquals(1, synced.synced());
        assertEquals(0, synced.pending());
        assertEquals(time, synced.rows().getFirst().checkedInAt());
        assertEquals(2, updates.get());
    }

    @Test
    void refreshAllowsAnotherCheckInOnlyAfterTheSheetConfirmsTheCellWasCleared() throws Exception {
        var store = new AttendanceStore(testDatabase(), json, "google", UUID.randomUUID().toString(), "Test");
        var time = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        var preview = new PreviewRoster("");
        var service = new CheckInService(preview, store, sheets, Clock.fixed(time, ZoneOffset.UTC));
        var sessions = new AttendanceSessions(store);
        var location = new Location(15.968447, 108.260450);
        var first = sessions.open("Slot3", location, 150, 10, "");
        UUID browserId = UUID.randomUUID();
        assertEquals(CheckInService.Result.RECORDED, service.submit("001", "Sinh viên Mẫu", first, browserId, "Gamma", () -> true));

        value.set("formula");
        assertEquals(1, service.dashboard("Slot3", true).synced());
        value.set("false");
        assertEquals(1, service.dashboard("Slot3", false).synced());
        failedReadsRemaining.set(1);
        var offline = service.dashboard("Slot3", true);
        assertTrue(offline.cachedRoster());
        assertEquals(1, offline.synced());
        assertEquals(CheckInService.Result.DUPLICATE,
                service.submit("001", "Sinh viên Mẫu", first, UUID.randomUUID(), "Alpha", () -> true));
        assertEquals(1, updates.get());

        var refreshed = service.dashboard("Slot3", true);
        assertEquals(1, refreshed.missing());
        assertEquals(0, refreshed.received());
        assertNull(refreshed.rows().getFirst().address());
        assertEquals(1, updates.get());

        sessions.close(first.id());
        var second = sessions.open("Slot3", location, 150, 10, "");
        var nextTime = time.plusSeconds(30);
        var reopened = new CheckInService(preview, store, sheets, Clock.fixed(nextTime, ZoneOffset.UTC));
        try (var requests = Executors.newVirtualThreadPerTaskExecutor()) {
            var one = requests.submit(() -> reopened.submit("001", "Sinh viên Mẫu", second, browserId, "Alpha", () -> true));
            var two = requests.submit(() -> reopened.submit("001", "Sinh viên Mẫu", second, UUID.randomUUID(), "Alpha", () -> true));
            assertEquals(1, Stream.of(one.get(), two.get())
                    .filter(CheckInService.Result.RECORDED::equals).count());
        }
        assertEquals(2, updates.get());
        assertEquals("true", value.get());
        var row = reopened.dashboard("Slot3", true).rows().getFirst();
        assertEquals(CheckInService.Status.SYNCED, row.status());
        assertEquals(nextTime, row.checkedInAt());
        assertEquals("Alpha", row.address());

        value.set("blank");
        assertEquals(1, reopened.dashboard("Slot3", true).missing());
    }

    private JdbcTemplate testDatabase() {
        String mysqlUrl = System.getenv("ATTENDANCE_MYSQL_TEST_URL");
        assumeTrue(mysqlUrl != null, "Requires the test MySQL database");
        var ds = new DriverManagerDataSource(mysqlUrl, System.getenv("ATTENDANCE_MYSQL_TEST_USER"),
                System.getenv("ATTENDANCE_MYSQL_TEST_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("schema.sql")).execute(ds);
        return new JdbcTemplate(ds);
    }

    private void serve(HttpExchange exchange) throws IOException {
        String response;
        int status = 200;
        if ("GET".equals(exchange.getRequestMethod())) {
            if (failedReadsRemaining.getAndUpdate(remaining -> Math.max(0, remaining - 1)) > 0) {
                exchange.sendResponseHeaders(503, -1);
                exchange.close();
                return;
            }
            readQuery.set(exchange.getRequestURI().getQuery());
            var root = json.createObjectNode();
            root.putObject("properties").put("title", spreadsheetTitle.get());
            var sheet = root.putArray("sheets").addObject();
            sheet.putObject("properties").put("title", "Trang tính1").put("sheetId", 0);
            var rows = sheet.putArray("data").addObject().putArray("rowData");
            var headers = rows.addObject().putArray("values");
            headers.addObject().put("formattedValue", "MSSV");
            headers.addObject().put("formattedValue", "Họ và tên");
            for (String slot : AttendanceSessions.SLOTS) {
                headers.addObject().put("formattedValue", slot);
            }
            var student = rows.addObject().putArray("values");
            student.addObject().put("formattedValue", "001");
            student.addObject().put("formattedValue", "Sinh viên Mẫu");
            student.addObject();
            student.addObject();
            var cell = student.addObject();
            if (!"blank".equals(value.get())) {
                var target = cell.putObject("userEnteredValue");
                if ("formula".equals(value.get())) {
                    target.put("formulaValue", "=FALSE()");
                } else {
                    target.put("boolValue", Boolean.parseBoolean(value.get()));
                }
            }
            response = json.writeValueAsString(root);
        } else {
            updatedPath.set(exchange.getRequestURI().getPath());
            updatedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            updates.incrementAndGet();
            if (failedWritesRemaining.getAndUpdate(remaining -> Math.max(0, remaining - 1)) > 0) {
                status = 503;
                response = "{}";
            } else {
                value.set("true");
                response = "{\"updatedCells\":1,\"updatedData\":{\"values\":[[true]]}}";
            }
        }
        var bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var body = exchange.getResponseBody()) {
            body.write(bytes);
        }
    }
}
