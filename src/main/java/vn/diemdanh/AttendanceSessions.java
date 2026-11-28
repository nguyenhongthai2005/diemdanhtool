package vn.diemdanh;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

@Service
class AttendanceSessions {
    static final List<String> SLOTS = IntStream.rangeClosed(1, 10).mapToObj(i -> "Slot" + i).toList();
    static final Duration GRANT_DURATION = Duration.ofMinutes(3);
    static final int MIN_RADIUS_METERS = 25;
    static final int MAX_RADIUS_METERS = 2_000;

    private final AttendanceStore store;

    AttendanceSessions(AttendanceStore store) {
        this.store = store;
    }

    Session open(String slot, Location location, int radius, int minutes, String publicOrigin) {
        if (!SLOTS.contains(slot) || !Location.validCoordinates(location.latitude(), location.longitude())
                || radius < MIN_RADIUS_METERS || radius > MAX_RADIUS_METERS || minutes < 1 || minutes > 120) {
            throw new IllegalArgumentException("Kiểm tra lại slot, tọa độ, bán kính (%d–%d m) và thời lượng (1–120 phút)."
                    .formatted(MIN_RADIUS_METERS, MAX_RADIUS_METERS));
        }
        Instant now = Instant.now();
        var session = new Session(UUID.randomUUID(), slot, location, radius,
                now.plus(Duration.ofMinutes(minutes)), publicOrigin, null);
        store.open(session, now);
        return session;
    }

    void close(UUID id) {
        store.close(id, Instant.now());
    }

    Session find(UUID id) {
        return store.findSession(id);
    }

    Session active() {
        return store.active(Instant.now());
    }

    boolean isOpen(Session session, Instant now) {
        return session != null && session.isOpenAt(now);
    }

    public record Session(UUID id, String slot, Location location, int radius, Instant endsAt,
                          String publicOrigin, Instant closedAt) {
        boolean isOpenAt(Instant now) {
            return closedAt == null && now.isBefore(endsAt);
        }
    }
}
