package vn.diemdanh;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LocationTest {
    private final Location classroom = new Location(16.05, 108.20);

    @Test
    void acceptsAccurateLocationWithinRadius() {
        assertEquals(Location.Verdict.INSIDE, new Location(16.0505, 108.20).assess(classroom, 10, 100).verdict());
        assertEquals(Location.Verdict.INSIDE, classroom.assess(classroom, 110, 150).verdict());
    }

    @Test
    void rejectsLocationOutsideRadius() {
        assertEquals(Location.Verdict.OUTSIDE, new Location(16.052, 108.20).assess(classroom, 10, 100).verdict());
    }

    @Test
    void rejectsUncertainPositionNearBoundaryOrWithHighError() {
        assertEquals(Location.Verdict.UNCERTAIN, new Location(16.0508, 108.20).assess(classroom, 20, 100).verdict());
        assertEquals(Location.Verdict.UNCERTAIN, classroom.assess(classroom, 200, 150).verdict());
        assertEquals(Location.Verdict.UNCERTAIN, classroom.assess(classroom, 50_000, 1_000).verdict());
    }

    @Test
    void rejectsInvalidCoordinatesOrAccuracy() {
        assertEquals(Location.Verdict.INVALID, new Location(Double.NaN, 108.20).assess(classroom, 10, 100).verdict());
        assertEquals(Location.Verdict.INVALID, classroom.assess(classroom, 0, 100).verdict());
    }
}
