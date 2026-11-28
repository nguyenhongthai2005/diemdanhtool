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
    private static final String FPT_CAMPUS = "Đại học FPT Đà Nẵng";
    private static final double BUILDING_DISTANCE_METERS = 70;
    private static final double CAMPUS_DISTANCE_METERS = 130;
    private static final double LOCALITY_DISTANCE_METERS = 1_500;
    // Approximate reference points on the campus map for the two named buildings.
    private static final Place ALPHA = new Place("Tòa Alpha", new Location(15.96855, 108.25983));
    private static final Place GAMMA = new Place("Tòa Gamma", new Location(15.96860, 108.26049));

    private final List<Place> places;
    private final NearbyMap nearbyMap;

    ApproximateAddress() throws IOException {
        nearbyMap = new NearbyMap();
        try (var reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource("geonames-vn.tsv").getInputStream(), StandardCharsets.UTF_8))) {
            places = reader.lines().map(line -> line.split("\\t")).map(Place::parse).toList();
        }
    }

    String describe(Location position, double accuracy) {
        double distanceToAlpha = position.distanceTo(ALPHA.center());
        double distanceToGamma = position.distanceTo(GAMMA.center());
        double closestBuilding = Math.min(distanceToAlpha, distanceToGamma);
        if (closestBuilding + accuracy <= BUILDING_DISTANCE_METERS
                && Math.abs(distanceToAlpha - distanceToGamma) > 2 * accuracy) {
            Place building = distanceToAlpha < distanceToGamma ? ALPHA : GAMMA;
            return "Gần " + building.name() + " · " + FPT_CAMPUS;
        }
        if (closestBuilding + accuracy <= CAMPUS_DISTANCE_METERS) {
            return "Khu vực " + FPT_CAMPUS;
        }

        String nearby = nearbyMap.describe(position, accuracy);
        if (nearby != null) {
            return nearby;
        }
        Place nearest = null;
        double bestDistance = LOCALITY_DISTANCE_METERS - accuracy;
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
