package vn.diemdanh;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ApproximateAddressTest {
    private final ApproximateAddress addresses = new ApproximateAddress();

    ApproximateAddressTest() throws IOException {
    }

    @Test
    void identifiesTheClosestBuildingFromTheStudentsPosition() {
        assertEquals("Gần Tòa Gamma · Đại học FPT Đà Nẵng",
                addresses.describe(new Location(15.968447, 108.260450), 10));
        assertEquals("Gần Tòa Alpha · Đại học FPT Đà Nẵng",
                addresses.describe(new Location(15.96855, 108.25983), 10));
    }

    @Test
    void usesTheCampusWhenAccuracyCannotDistinguishTheBuildings() {
        assertEquals("Khu vực Đại học FPT Đà Nẵng",
                addresses.describe(new Location(15.968575, 108.26016), 10));
        assertEquals("Khu vực Đại học FPT Đà Nẵng",
                addresses.describe(new Location(15.968447, 108.260450), 60));
    }

    @Test
    void requiresLocalEvidenceForAnAddress() {
        assertEquals("Gần Đà Nẵng", addresses.describe(new Location(16.06778, 108.22083), 200));
        assertEquals("Trong vùng điểm danh · Chưa xác định được khu vực",
                addresses.describe(new Location(0, 0), 10));
    }

    @Test
    void identifiesGiangVanMinhFromNearbyStreetSegments() {
        assertEquals("Gần đường Giang Văn Minh",
                addresses.describe(new Location(16.04396, 108.20880), 60));
    }
}
