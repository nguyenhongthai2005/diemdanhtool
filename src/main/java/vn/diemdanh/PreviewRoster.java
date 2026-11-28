package vn.diemdanh;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component
class PreviewRoster {
    private final SheetLayout sample;
    private final SheetLayout loaded;
    private final String readError;

    PreviewRoster(@Value("${preview.google-sheet-id:}") String spreadsheetId) throws IOException {
        sample = SheetLayout.read(new ClassPathResource("sample-sheet.csv").getInputStream());
        SheetLayout layout = null;
        String error = null;
        if (!spreadsheetId.isBlank()) {
            try {
                layout = readGoogleSheet(spreadsheetId);
            } catch (IOException | IllegalArgumentException invalid) {
                error = "Chưa đọc được Google Sheet. Bạn có thể nạp CSV xuất từ tab điểm danh.";
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                error = "Kết nối đến Google Sheet bị gián đoạn. Bạn có thể nạp CSV để thử.";
            }
        }
        loaded = layout;
        readError = error;
    }

    SheetLayout current() {
        return loaded == null ? sample : loaded;
    }

    boolean isSample(SheetLayout layout) {
        return layout == sample;
    }

    String readError() {
        return readError;
    }

    private static SheetLayout readGoogleSheet(String spreadsheetId) throws IOException, InterruptedException {
        if (!spreadsheetId.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalArgumentException("ID Google Sheet không hợp lệ.");
        }
        URI csvUrl = URI.create("https://docs.google.com/spreadsheets/d/" + spreadsheetId
                + "/export?format=csv&gid=0");
        var request = HttpRequest.newBuilder(csvUrl).timeout(Duration.ofSeconds(8)).GET().build();
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL).build()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200
                    || !response.headers().firstValue("Content-Type").orElse("").startsWith("text/csv")) {
                throw new IOException("Google Sheets không trả về CSV.");
            }
            return SheetLayout.read(new ByteArrayInputStream(response.body()));
        }
    }
}
