package vn.diemdanh;

record Location(double latitude, double longitude) {
    private static final double EARTH_RADIUS_METERS = 6_371_000;
    static boolean validCoordinates(double latitude, double longitude) {
        return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180;
    }

    Assessment assess(Location center, double accuracy, int radius) {
        if (!validCoordinates(latitude, longitude) || !Double.isFinite(accuracy) || accuracy <= 0) {
            return new Assessment(Verdict.INVALID, Double.NaN);
        }
        double distance = distanceTo(center);
        if (distance - accuracy > radius) {
            return new Assessment(Verdict.OUTSIDE, distance);
        }
        if (distance + accuracy > radius) {
            return new Assessment(Verdict.UNCERTAIN, distance);
        }
        return new Assessment(Verdict.INSIDE, distance);
    }

    double distanceTo(Location other) {
        double firstLatitude = Math.toRadians(latitude);
        double secondLatitude = Math.toRadians(other.latitude);
        double deltaLatitude = secondLatitude - firstLatitude;
        double deltaLongitude = Math.toRadians(other.longitude - longitude);
        double chord = Math.pow(Math.sin(deltaLatitude / 2), 2)
                + Math.cos(firstLatitude) * Math.cos(secondLatitude)
                * Math.pow(Math.sin(deltaLongitude / 2), 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(Math.min(1, Math.max(0, chord))));
    }

    enum Verdict {
        INSIDE, OUTSIDE, UNCERTAIN, INVALID
    }

    record Assessment(Verdict verdict, double distanceMeters) {}
}
