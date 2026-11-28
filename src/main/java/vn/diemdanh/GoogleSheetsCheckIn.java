package vn.diemdanh;

import com.google.auth.oauth2.GoogleCredentials;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class GoogleSheetsCheckIn implements AutoCloseable {
    private static final String FIELDS = "sheets(data(rowData(values(formattedValue,userEnteredValue))))";
    private static final String ROSTER_FIELDS =
            "properties(title),sheets(properties(sheetId,title),data(rowData(values(formattedValue,userEnteredValue))))";
    private final URI spreadsheet;
    private final String tab;
    private final String tabRange;
    private final GoogleCredentials credentials;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();

    GoogleSheetsCheckIn(URI spreadsheet, String tab, GoogleCredentials credentials, ObjectMapper json) {
        this.spreadsheet = spreadsheet;
        this.tab = tab;
        this.tabRange = "'" + tab.replace("'", "''") + "'";
        this.credentials = credentials;
        this.json = json;
    }

    boolean markPresent(String studentId, String fullName, String slot) throws IOException, InterruptedException {
        JsonNode rows = rowsFrom(readSheet(FIELDS));
        SheetLayout layout = layoutOf(rows);
        var match = layout.findCell(studentId, fullName, slot);
        JsonNode cell = rows.path(match.student().row() - 1).path("values").path(match.slot().columnIndex());
        JsonNode entered = cell.path("userEnteredValue");
        JsonNode checkbox = entered.path("boolValue");
        if (checkbox.isBoolean() && checkbox.asBoolean()) {
            return false;
        }
        if (!isUnchecked(cell)) {
            throw new IOException("The attendance cell is not an empty or boolean cell.");
        }

        String range = tabRange + "!" + match.address();
        String url = spreadsheet + "/values/" + encode(range)
                + "?valueInputOption=RAW&includeValuesInResponse=true&responseValueRenderOption=UNFORMATTED_VALUE";
        var update = request(url)
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"values\":[[true]]}"))
                .build();
        JsonNode receipt = send(update);
        JsonNode updated = receipt.at("/updatedData/values/0/0");
        if (receipt.path("updatedCells").asInt() != 1 || !updated.isBoolean() || !updated.asBoolean()) {
            throw new IOException("Google Sheets did not confirm the attendance cell update.");
        }
        return true;
    }

    AttendanceRoster loadRoster() throws IOException, InterruptedException {
        JsonNode sheet = readSheet(ROSTER_FIELDS);
        JsonNode rows = rowsFrom(sheet);
        SheetLayout layout = layoutOf(rows);
        var checkedCells = new HashSet<String>();
        var uncheckedCells = new HashSet<String>();
        for (var student : layout.students().values()) {
            JsonNode cells = rows.path(student.row() - 1).path("values");
            for (var slot : layout.slots()) {
                JsonNode cell = cells.path(slot.columnIndex());
                if (cell.at("/userEnteredValue/boolValue").asBoolean(false)) {
                    checkedCells.add(slot.column() + student.row());
                } else if (isUnchecked(cell)) {
                    uncheckedCells.add(slot.column() + student.row());
                }
            }
        }
        var tabProperties = sheet.at("/sheets/0/properties");
        int gid = tabProperties.path("sheetId").asInt(-1);
        String path = spreadsheet.getPath();
        String sheetLink = "https://docs.google.com/spreadsheets/d/" + path.substring(path.lastIndexOf('/') + 1)
                + "/edit" + (gid < 0 ? "" : "?gid=" + gid);
        var source = new AttendanceRoster.Source(sheet.at("/properties/title").asString("Google Sheets"),
                tabProperties.path("title").asString(tab), sheetLink);
        return new AttendanceRoster(layout, Set.copyOf(checkedCells), source, uncheckedCells);
    }

    private static boolean isUnchecked(JsonNode cell) {
        JsonNode entered = cell.path("userEnteredValue");
        JsonNode checkbox = entered.path("boolValue");
        return checkbox.isBoolean() ? !checkbox.asBoolean()
                : entered.isMissingNode() && cell.path("formattedValue").asString("").isEmpty();
    }

    private JsonNode readSheet(String fields) throws IOException, InterruptedException {
        var sheetRequest = request(spreadsheet + "?ranges=" + encode(tabRange) + "&fields=" + encode(fields))
                .GET().build();
        return send(sheetRequest);
    }

    private static JsonNode rowsFrom(JsonNode sheet) throws IOException {
        JsonNode rows = sheet.at("/sheets/0/data/0/rowData");
        if (!rows.isArray()) {
            throw new IOException("Google Sheets did not return attendance rows.");
        }
        return rows;
    }

    private static SheetLayout layoutOf(JsonNode rows) throws IOException {
        var values = new ArrayList<List<String>>();
        for (JsonNode row : rows) {
            var cells = new ArrayList<String>();
            for (JsonNode cell : row.path("values")) {
                cells.add(cell.path("formattedValue").asString(""));
            }
            values.add(cells);
        }
        try {
            return SheetLayout.fromRows(values);
        } catch (IllegalArgumentException invalidLayout) {
            throw new IOException("Attendance sheet layout is invalid.", invalidLayout);
        }
    }

    private HttpRequest.Builder request(String url) throws IOException {
        credentials.refreshIfExpired();
        return HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(8))
                .header("Authorization", "Bearer " + credentials.getAccessToken().getTokenValue())
                .header("Accept", "application/json");
    }

    private JsonNode send(HttpRequest request) throws IOException, InterruptedException {
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Google Sheets returned HTTP " + response.statusCode() + ".");
        }
        try {
            return json.readTree(response.body());
        } catch (JacksonException invalidResponse) {
            throw new IOException("Google Sheets returned an invalid response.", invalidResponse);
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @Override
    public void close() {
        http.close();
    }
}
