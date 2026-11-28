package vn.diemdanh;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MapCoordinates {
    private static final String DECIMAL = "[+-]?\\d+(?:\\.\\d+)?";
    private static final String DEGREES = "(\\d{1,3})\\s*°\\s*(\\d{1,2})\\s*['′’]\\s*(\\d{1,2}(?:\\.\\d+)?)\\s*[\"″”]\\s*";
    private static final Pattern DECIMAL_PAIR = Pattern.compile("(" + DECIMAL + ")\\s*,\\s*(" + DECIMAL + ")");
    private static final Pattern DMS_PAIR = Pattern.compile(DEGREES + "([NS])\\s*,?\\s*" + DEGREES + "([EW])",
            Pattern.CASE_INSENSITIVE);

    private MapCoordinates() {}

    static Location parse(String text) {
        String coordinates = text.strip();
        Matcher decimal = DECIMAL_PAIR.matcher(coordinates);
        if (decimal.matches()) {
            return validLocation(Double.parseDouble(decimal.group(1)), Double.parseDouble(decimal.group(2)));
        }
        Matcher dms = DMS_PAIR.matcher(coordinates);
        if (dms.matches()) {
            return validLocation(toDecimal(dms, 1), toDecimal(dms, 5));
        }
        throw new IllegalArgumentException("Hãy dán đầy đủ vĩ độ và kinh độ từ Google Maps. Ví dụ 16.043833, 108.209389.");
    }

    private static double toDecimal(Matcher coordinate, int start) {
        int degrees = Integer.parseInt(coordinate.group(start));
        int minutes = Integer.parseInt(coordinate.group(start + 1));
        double seconds = Double.parseDouble(coordinate.group(start + 2));
        if (minutes >= 60 || seconds >= 60) {
            throw new IllegalArgumentException("Phút và giây trong tọa độ phải nhỏ hơn 60.");
        }
        double decimal = degrees + minutes / 60.0 + seconds / 3600.0;
        char direction = Character.toUpperCase(coordinate.group(start + 3).charAt(0));
        return direction == 'S' || direction == 'W' ? -decimal : decimal;
    }

    private static Location validLocation(double latitude, double longitude) {
        if (!Location.validCoordinates(latitude, longitude)) {
            throw new IllegalArgumentException("Tọa độ ngoài phạm vi. Vĩ độ từ −90 đến 90, kinh độ từ −180 đến 180.");
        }
        return new Location(latitude, longitude);
    }
}
