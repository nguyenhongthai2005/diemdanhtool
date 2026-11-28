package vn.diemdanh;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
class ApproximateAddress {
    private final List<Place> places;

    ApproximateAddress() throws IOException {
        try (var reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource("geonames-vn.tsv").getInputStream(), StandardCharsets.UTF_8))) {
            places = reader.lines().map(line -> line.split("\\t")).map(Place::parse).toList();
        }
    }

    String describe(Location position) {
        Place nearest = null;
        double bestDistance = 20_000;
        for (var place : places) {
            double distance = position.distanceTo(place.center());
            if (distance < bestDistance) {
                nearest = place;
                bestDistance = distance;
            }
        }
        return nearest == null ? "Trong vùng điểm danh · Chưa xác định được khu vực" : "Gần " + nearest.name();
    }

    private record Place(String name, Location center) {
        static Place parse(String[] columns) {
            return new Place(columns[2], new Location(Double.parseDouble(columns[0]), Double.parseDouble(columns[1])));
        }
    }
}
