package vn.diemdanh;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Controller
class AttendanceController {
    private static final Logger LOG = LoggerFactory.getLogger(AttendanceController.class);
    private static final String GRANT = "attendanceLocationGrant";
    private static final String BROWSER_COOKIE = "attendance_browser";
    private static final String LAST_PUBLIC_ORIGIN = "attendancePublicOrigin";
    private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("HH:mm")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final DateTimeFormatter CHECK_IN_TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final List<String> FILTERS = List.of("ALL", "SYNCED", "PENDING", "REVIEW", "MISSING");

    private final AttendanceSessions sessions;
    private final CheckInService checkIns;
    private final ApproximateAddress addresses;
    private final String publicBaseUrl;

    AttendanceController(AttendanceSessions sessions, CheckInService checkIns, ApproximateAddress addresses,
                         @Value("${attendance.public-base-url:}") String publicBaseUrl) {
        this.sessions = sessions;
        this.checkIns = checkIns;
        this.addresses = addresses;
        this.publicBaseUrl = publicBaseUrl;
    }

    @GetMapping({"/admin", "/admin/"})
    String admin(@RequestParam(defaultValue = "false") boolean refresh, HttpSession browser, Model model)
            throws IOException, WriterException {
        model.addAttribute("publicOrigin", browser.getAttribute(LAST_PUBLIC_ORIGIN) instanceof String origin
                ? origin : publicBaseUrl);
        return adminPage(model, refresh);
    }

    @GetMapping("/admin/attendance")
    String attendance(@RequestParam(required = false) String slot, @RequestParam(defaultValue = "ALL") String status,
                      @RequestParam(defaultValue = "false") boolean refresh, Model model) {
        var active = sessions.active();
        String selectedSlot = slot != null && AttendanceSessions.SLOTS.contains(slot)
                ? slot : active == null ? AttendanceSessions.SLOTS.getFirst() : active.slot();
        String selectedStatus = FILTERS.contains(status) ? status : "ALL";
        model.addAttribute("slots", AttendanceSessions.SLOTS);
        model.addAttribute("slot", selectedSlot);
        model.addAttribute("status", selectedStatus);
        model.addAttribute("demoMode", checkIns.demoMode());
        try {
            var dashboard = checkIns.dashboard(selectedSlot, refresh);
            model.addAttribute("dashboard", dashboard);
            model.addAttribute("rows", dashboard.rows().stream()
                    .filter(row -> "ALL".equals(selectedStatus) || row.status().name().equals(selectedStatus))
                    .map(row -> new AttendanceRow(row.student(), row.status().name(),
                            row.checkedInAt() == null ? null : CHECK_IN_TIME.format(row.checkedInAt()), row.address()))
                    .toList());
        } catch (IOException unavailable) {
            LOG.warn("Could not load the attendance roster ({})", unavailable.getClass().getSimpleName());
            model.addAttribute("error", "Chưa tải được danh sách điểm danh. Hãy thử làm mới.");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            model.addAttribute("error", "Yêu cầu bị gián đoạn. Hãy thử làm mới.");
        }
        return "attendance-dashboard";
    }

    @GetMapping({"/admin/sessions", "/admin/sessions/"})
    String returnToAdmin() {
        return "redirect:/admin";
    }

    @PostMapping("/admin/sessions")
    String open(@RequestParam String slot, @RequestParam String mapCoordinates,
                @RequestParam int radius, @RequestParam int minutes,
                @RequestParam(required = false) String publicOrigin,
                HttpSession browser, Model model) throws IOException, WriterException {
        String address = publicOrigin == null ? publicBaseUrl : publicOrigin;
        try {
            String origin = normalizePublicOrigin(address);
            sessions.open(slot, MapCoordinates.parse(mapCoordinates), radius, minutes, origin);
            browser.setAttribute(LAST_PUBLIC_ORIGIN, origin);
            return "redirect:/admin";
        } catch (IllegalArgumentException invalid) {
            model.addAttribute("error", invalid.getMessage());
            model.addAttribute("selectedSlot", slot);
            model.addAttribute("mapCoordinates", mapCoordinates);
            model.addAttribute("radius", radius);
            model.addAttribute("minutes", minutes);
            model.addAttribute("publicOrigin", address);
            return adminPage(model, false);
        }
    }

    @PostMapping("/admin/sessions/{id}/close")
    String close(@PathVariable UUID id) {
        sessions.close(id);
        return "redirect:/admin";
    }

    @GetMapping({"/check-in", "/check-in/"})
    String missingCheckInCode(Model model) {
        model.addAttribute("missingQr", true);
        model.addAttribute("open", false);
        return "attendance-gate";
    }

    @GetMapping({"/check-in/{id}", "/check-in/{id}/"})
    String checkIn(@PathVariable UUID id, HttpSession browser, Model model,
                   @CookieValue(name = BROWSER_COOKIE, required = false) String browserCookie,
                   HttpServletRequest request, HttpServletResponse response) {
        ensureBrowserCookie(browserCookie, request, response);
        return checkInPage(id, browser, model);
    }

    @GetMapping({"/check-in/{id}/location", "/check-in/{id}/location/"})
    String returnToCheckIn(@PathVariable UUID id) {
        return "redirect:/check-in/" + id;
    }

    @PostMapping("/check-in/{id}/location")
    String checkLocation(@PathVariable UUID id, @RequestParam double latitude, @RequestParam double longitude,
                         @RequestParam double accuracy, HttpSession browser, RedirectAttributes feedback,
                         @CookieValue(name = BROWSER_COOKIE, required = false) String browserCookie,
                         HttpServletRequest request, HttpServletResponse response) {
        browser.removeAttribute(GRANT);
        Instant now = Instant.now();
        var session = sessions.find(id);
        if (!sessions.isOpen(session, now)) {
            return "redirect:/check-in/" + id;
        }
        var position = new Location(latitude, longitude);
        var assessment = position.assess(session.location(), accuracy, session.radius());
        var verdict = assessment.verdict();
        if (verdict == Location.Verdict.INSIDE) {
            UUID browserId = ensureBrowserCookie(browserCookie, request, response);
            browser.setAttribute(GRANT, new LocationGrant(id, browserId, now.plus(AttendanceSessions.GRANT_DURATION),
                    addresses.describe(position, accuracy)));
            return "redirect:/check-in/" + id;
        }
        feedback.addFlashAttribute("locationError", switch (verdict) {
            case OUTSIDE -> "Bạn đang ở ngoài vùng điểm danh.";
            case UNCERTAIN -> accuracy > session.radius()
                    ? "Vị trí thiết bị báo quá thô. Sai số lớn hơn bán kính điểm danh, kể cả khi điểm đo trùng tâm."
                    : "Vùng sai số chạm ra ngoài vùng điểm danh. Hãy thử lấy lại vị trí.";
            default -> "Vị trí gửi lên không hợp lệ. Hãy thử lại.";
        });
        if (verdict != Location.Verdict.INVALID) {
            feedback.addFlashAttribute("locationDetails", "Điểm đo cách tâm vùng khoảng %d m. Sai số khoảng %d m. Bán kính điểm danh %d m."
                    .formatted(Math.round(assessment.distanceMeters()), Math.round(accuracy), session.radius()));
        }
        return "redirect:/check-in/" + id;
    }

    @PostMapping("/check-in/{id}/submit")
    String submit(@PathVariable UUID id, @RequestParam String studentId, @RequestParam String fullName,
                  HttpSession browser, Model model, RedirectAttributes feedback) {
        var session = sessions.find(id);
        var grant = currentGrant(session, browser, Instant.now());
        if (grant == null) {
            return requireLocation(id, feedback);
        }
        try {
            var result = checkIns.submit(studentId, fullName, session, grant.browserId(), grant.address(),
                    () -> currentGrant(session, browser, Instant.now()) == grant);
            if (result == CheckInService.Result.EXPIRED) {
                return requireLocation(id, feedback);
            }
            feedback.addFlashAttribute("checkInResult", switch (result) {
                case DUPLICATE -> "MSSV này đã điểm danh trong slot này.";
                case RECORDED -> checkIns.demoMode() ? "Đã ghi nhận check-in thử." : "Điểm danh thành công.";
                case PENDING -> "Đã nhận check-in. Đang chờ đồng bộ Google Sheets.";
                case REVIEW -> "Lượt check-in cần người phụ trách đối chiếu.";
                case EXPIRED -> throw new IllegalStateException("Expired check-in has no confirmation.");
            });
            return "redirect:/check-in/" + id;
        } catch (IllegalArgumentException invalidStudent) {
            model.addAttribute("checkInError", invalidStudent.getMessage());
        } catch (IOException failed) {
            LOG.warn("Could not confirm a Google Sheets check-in ({})", failed.getClass().getSimpleName());
            model.addAttribute("checkInError", "Chưa xác nhận được kết quả từ Google Sheets. Hãy thử lại.");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            model.addAttribute("checkInError", "Yêu cầu bị gián đoạn. Hãy thử lại.");
        }
        model.addAttribute("studentId", studentId);
        model.addAttribute("fullName", fullName);
        return checkInPage(id, browser, model);
    }

    private String requireLocation(UUID id, RedirectAttributes feedback) {
        feedback.addFlashAttribute("locationError", "Hãy xác nhận vị trí trước khi gửi thông tin.");
        return "redirect:/check-in/" + id;
    }

    private String adminPage(Model model, boolean refresh) throws IOException, WriterException {
        var active = sessions.active();
        model.addAttribute("slots", AttendanceSessions.SLOTS);
        model.addAttribute("minRadius", AttendanceSessions.MIN_RADIUS_METERS);
        model.addAttribute("maxRadius", AttendanceSessions.MAX_RADIUS_METERS);
        model.addAttribute("active", active);
        model.addAttribute("demoMode", checkIns.demoMode());
        if (!checkIns.demoMode()) {
            try {
                model.addAttribute("sheetConnection", checkIns.sheetConnection(refresh));
            } catch (IOException unavailable) {
                LOG.warn("Could not check Google Sheets from Admin ({})", unavailable.getClass().getSimpleName());
                model.addAttribute("sheetError", "Chưa đọc được Google Sheet. Hãy kiểm tra quyền chia sẻ và tên tab.");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                model.addAttribute("sheetError", "Kiểm tra kết nối bị gián đoạn. Hãy thử lại.");
            }
        }
        if (active != null) {
            UriComponentsBuilder base = active.publicOrigin().isBlank()
                    ? ServletUriComponentsBuilder.fromCurrentContextPath()
                    : UriComponentsBuilder.fromUriString(active.publicOrigin());
            String link = base.pathSegment("check-in", active.id().toString()).build().toUriString();
            var qr = new MultiFormatWriter().encode(link, BarcodeFormat.QR_CODE, 320, 320);
            var image = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(qr, "PNG", image);
            model.addAttribute("qrImage", "data:image/png;base64," + Base64.getEncoder().encodeToString(image.toByteArray()));
            model.addAttribute("checkInUrl", link);
            model.addAttribute("closingTime", LOCAL_TIME.format(active.endsAt()));
            model.addAttribute("mapCenter", String.format(Locale.ROOT, "%.6f, %.6f",
                    active.location().latitude(), active.location().longitude()));
        }
        return "attendance-admin";
    }

    private static String normalizePublicOrigin(String address) {
        if (address.isBlank()) {
            return "";
        }
        String message = "Dán link gốc của tunnel bắt đầu bằng https://, không kèm đường dẫn check-in.";
        URI uri;
        try {
            uri = URI.create(address.strip());
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(message, invalid);
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (!uri.getRawPath().isEmpty() && !"/".equals(uri.getRawPath()))
                || uri.getPort() == 0 || uri.getPort() > 65_535) {
            throw new IllegalArgumentException(message);
        }
        return "https://" + uri.getRawAuthority();
    }

    private String checkInPage(UUID id, HttpSession browser, Model model) {
        Instant now = Instant.now();
        var session = sessions.find(id);
        boolean open = sessions.isOpen(session, now);
        model.addAttribute("attendanceId", id);
        model.addAttribute("attendanceSession", session);
        model.addAttribute("open", open);
        model.addAttribute("allowed", currentGrant(session, browser, now) != null);
        model.addAttribute("demoMode", checkIns.demoMode());
        return "attendance-gate";
    }

    private LocationGrant currentGrant(AttendanceSessions.Session session, HttpSession browser, Instant now) {
        if (sessions.isOpen(session, now) && browser.getAttribute(GRANT) instanceof LocationGrant grant
                && grant.sessionId().equals(session.id()) && now.isBefore(grant.expiresAt())) {
            return grant;
        }
        return null;
    }

    private static UUID ensureBrowserCookie(String existing, HttpServletRequest request, HttpServletResponse response) {
        if (existing != null && existing.length() == 36) {
            try {
                return UUID.fromString(existing);
            } catch (IllegalArgumentException invalid) {
                // Replace a malformed identifier.
            }
        }
        UUID browserId = UUID.randomUUID();
        boolean secure = request.isSecure() || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
        var cookie = ResponseCookie.from(BROWSER_COOKIE, browserId.toString())
                .path(request.getContextPath() + "/check-in").httpOnly(true).secure(secure).sameSite("Lax")
                .maxAge(Duration.ofDays(1)).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        return browserId;
    }

    private record LocationGrant(UUID sessionId, UUID browserId, Instant expiresAt, String address) {}

    public record AttendanceRow(SheetLayout.Student student, String status, String time, String address) {}
}
