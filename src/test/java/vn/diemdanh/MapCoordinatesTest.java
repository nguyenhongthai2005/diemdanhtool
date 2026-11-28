package vn.diemdanh;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MapCoordinatesTest {
    @Test
    void readsDecimalCoordinates() {
        assertEquals(new Location(16.043833, 108.209389),
                MapCoordinates.parse(" 16.043833, 108.209389 "));
    }

    @Test
    void convertsTheGoogleMapsDegreesMinutesSecondsExample() {
        Location location = MapCoordinates.parse("16°02'37.8\"N 108°12'33.8\"E");

        assertEquals(16.0438333333, location.latitude(), 0.000000001);
        assertEquals(108.2093888889, location.longitude(), 0.000000001);
    }

    @Test
    void supportsSouthAndWestAndUnicodePrimes() {
        assertEquals(new Location(-16.5, -108.5), MapCoordinates.parse("16°30′0″S, 108°30′0″W"));
    }

    @Test
    void rejectsMissingOrOutOfRangeCoordinates() {
        assertThrows(IllegalArgumentException.class, () -> MapCoordinates.parse("16.043833"));
        assertThrows(IllegalArgumentException.class, () -> MapCoordinates.parse("108.209389, 16.043833"));
        assertThrows(IllegalArgumentException.class, () -> MapCoordinates.parse("16°60'37.8\"N 108°12'33.8\"E"));
    }
}
