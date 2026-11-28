package vn.diemdanh;

import org.springframework.core.io.ClassPathResource;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class NearbyMap {
    private static final double METERS_PER_DEGREE = Math.PI * 6_371_000 / 180;
    private final List<Segment> places;
    private final List<Segment> streets;

    NearbyMap() throws IOException {
        places = read("osm-da-nang-places.tsv");
        streets = read("osm-da-nang-streets.tsv");
    }

    String describe(Location position, double accuracy) {
        double longitudeScale = METERS_PER_DEGREE * Math.cos(Math.toRadians(position.latitude()));
        String place = nearest(places, position, longitudeScale, 55 - accuracy);
        if (place != null) {
            return "Gần " + place;
        }
        String street = nearest(streets, position, longitudeScale, 180 - accuracy);
        if (street == null) {
            return null;
        }
        return street.regionMatches(true, 0, "Đường ", 0, 6)
                ? "Gần đường " + street.substring(6)
                : "Gần đường " + street;
    }

    private static String nearest(List<Segment> segments, Location position, double longitudeScale, double limit) {
        if (limit <= 0) {
            return null;
        }
        double best = limit * limit;
        String nearest = null;
        for (Segment segment : segments) {
            double distance = segment.distanceSquared(position, longitudeScale);
            if (distance < best) {
                best = distance;
                nearest = segment.name();
            }
        }
        return nearest;
    }

    private static List<Segment> read(String resource) throws IOException {
        var segments = new ArrayList<Segment>();
        try (var reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(resource).getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] fields = line.split("\\t");
                Location start = coordinate(fields, 1);
                if (fields.length == 3) {
                    segments.add(new Segment(fields[0], start, start));
                }
                for (int index = 3; index < fields.length; index += 2) {
                    Location end = coordinate(fields, index);
                    segments.add(new Segment(fields[0], start, end));
                    start = end;
                }
            }
        }
        return List.copyOf(segments);
    }

    private static Location coordinate(String[] fields, int index) {
        return new Location(Double.parseDouble(fields[index]), Double.parseDouble(fields[index + 1]));
    }

    private record Segment(String name, Location start, Location end) {
        double distanceSquared(Location position, double longitudeScale) {
            double x = (start.longitude() - position.longitude()) * longitudeScale;
            double y = (start.latitude() - position.latitude()) * METERS_PER_DEGREE;
            double dx = (end.longitude() - start.longitude()) * longitudeScale;
            double dy = (end.latitude() - start.latitude()) * METERS_PER_DEGREE;
            double length = dx * dx + dy * dy;
            double along = length == 0 ? 0 : Math.clamp(-(x * dx + y * dy) / length, 0, 1);
            double east = x + along * dx;
            double north = y + along * dy;
            return east * east + north * north;
        }
    }
}
