package vn.diemdanh;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SheetLayoutTest {
    private static final String HEADER =
            "MSSV,Họ và tên,Slot1,Slot2,Slot3,Slot4,Slot5,Slot6,Slot7,Slot8,Slot9,Slot10\n";

    @Test
    void preservesSheetRowsAndIgnoresSummary() throws IOException {
        var layout = read(HEADER + "SV001,Nguyễn Văn An\n\nSV002,Trần Thị Bình\n,,0,0\n");

        assertEquals(2, layout.students().size());
        assertEquals("E2", layout.findCell("sv001", "Nguyễn Văn An", "Slot3").address());
        assertEquals("L4", layout.findCell("SV002", "Trần Thị Bình", "Slot10").address());
    }

    @Test
    void handlesCsvQuotingBomAndUnicodeNameVariations() throws IOException {
        var layout = read("\uFEFF" + HEADER + "SV001,\"Nguyễn, Văn An\"\n");

        assertEquals("C2", layout.findCell(" sv001 ", "Nguye\u0302\u0303n,   Va\u0306n An", "Slot1").address());
    }

    @Test
    void looksUpColumnsFromHeaders() throws IOException {
        var layout = read("Slot3," + HEADER.replace(",Slot3", "") + "FALSE,SV001,Nguyễn Văn An\n");

        assertEquals("A2", layout.findCell("SV001", "Nguyễn Văn An", "Slot3").address());
        assertEquals("D2", layout.findCell("SV001", "Nguyễn Văn An", "Slot1").address());
    }

    @Test
    void rejectsWrongStudentNameOrSlot() throws IOException {
        var layout = read(HEADER + "SV001,Nguyễn Văn An\n");

        assertThrows(IllegalArgumentException.class, () -> layout.findCell("SV001", "Nguyễn Văn Bình", "Slot3"));
        assertThrows(IllegalArgumentException.class, () -> layout.findCell("SV999", "Nguyễn Văn An", "Slot3"));
        assertThrows(IllegalArgumentException.class, () -> layout.findCell("SV001", "Nguyễn Văn An", "Slot11"));
    }

    @Test
    void rejectsDuplicateOrMissingStudentFields() {
        var duplicate = assertThrows(IllegalArgumentException.class,
                () -> read(HEADER + "SV001,Nguyễn Văn An\nsv001,Trần Thị Bình\n"));
        assertTrue(duplicate.getMessage().contains("dòng 2 và 3"));

        var missing = assertThrows(IllegalArgumentException.class, () -> read(HEADER + "SV001,\n"));
        assertTrue(missing.getMessage().contains("Dòng 2"));
    }

    @Test
    void rejectsMissingSlotAndMalformedCsv() {
        var missing = assertThrows(IllegalArgumentException.class,
                () -> read(HEADER.replace(",Slot10", "") + "SV001,Nguyễn Văn An\n"));
        assertTrue(missing.getMessage().contains("Slot10"));

        assertThrows(IOException.class, () -> read(HEADER + "SV001,\"Nguyễn Văn An\n"));
    }

    private SheetLayout read(String csv) throws IOException {
        return SheetLayout.read(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    }
}
