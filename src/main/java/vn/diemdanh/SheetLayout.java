package vn.diemdanh;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVRecord;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

record SheetLayout(List<Slot> slots, Map<String, Student> students) {
    private static final CSVFormat SHEET_CSV = CSVFormat.DEFAULT.builder()
            .setIgnoreEmptyLines(false)
            .get();

    static SheetLayout read(InputStream input) throws IOException {
        try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8.newDecoder()))) {
            reader.mark(1);
            if (reader.read() != '\uFEFF') {
                reader.reset();
            }
            try (var parser = SHEET_CSV.parse(reader)) {
                return fromRows(parser.stream().map(CSVRecord::toList).toList());
            }
        } catch (UncheckedIOException invalidCsv) {
            throw invalidCsv.getCause();
        }
    }

    static SheetLayout fromRows(List<List<String>> rows) {
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("Danh sách chưa có dữ liệu.");
        }
        var headers = rows.getFirst();
        var columns = new HashMap<String, Integer>();
        for (int col = 0; col < headers.size(); col++) {
            String header = normalize(headers.get(col));
            if (!header.isEmpty() && columns.putIfAbsent(header, col) != null) {
                throw new IllegalArgumentException("Hàng tiêu đề có cột trùng tên.");
            }
        }
        int idColumn = requiredColumn(columns, "MSSV");
        int nameColumn = requiredColumn(columns, "Họ và tên");
        var slots = new ArrayList<Slot>(10);
        for (String name : AttendanceSessions.SLOTS) {
            int column = requiredColumn(columns, name);
            slots.add(new Slot(name, columnName(column), column));
        }
        var students = new HashMap<String, Student>();
        for (int index = 1; index < rows.size(); index++) {
            var record = rows.get(index);
            String id = idColumn < record.size() ? record.get(idColumn).strip() : "";
            String name = nameColumn < record.size() ? record.get(nameColumn).strip() : "";
            if (id.isEmpty() && name.isEmpty()) {
                continue;
            }
            int row = index + 1;
            if (id.isEmpty() || name.isEmpty()) {
                throw new IllegalArgumentException("Dòng " + row + " thiếu MSSV hoặc họ tên.");
            }
            var existing = students.putIfAbsent(normalize(id), new Student(id, name, row));
            if (existing != null) {
                throw new IllegalArgumentException("MSSV bị trùng ở dòng " + existing.row() + " và " + row + ".");
            }
        }
        if (students.isEmpty()) {
            throw new IllegalArgumentException("Danh sách chưa có sinh viên.");
        }
        return new SheetLayout(List.copyOf(slots), Map.copyOf(students));
    }

    CellMatch findCell(String studentId, String fullName, String slotName) {
        Student student = students.get(normalize(studentId));
        if (student == null) {
            throw new IllegalArgumentException("Không tìm thấy MSSV trong danh sách.");
        }
        if (!normalize(student.fullName()).equals(normalize(fullName))) {
            throw new IllegalArgumentException("Họ tên chưa khớp với MSSV.");
        }
        Slot slot = slots.stream()
                .filter(value -> value.name().equalsIgnoreCase(slotName.strip()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Slot không hợp lệ."));
        return new CellMatch(student, slot, slot.column() + student.row());
    }

    private static int requiredColumn(Map<String, Integer> columns, String header) {
        Integer column = columns.get(normalize(header));
        if (column == null) {
            throw new IllegalArgumentException("Hàng tiêu đề thiếu cột " + header + ".");
        }
        return column;
    }

    static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC)
                .replaceAll("(?U)\\s+", " ")
                .strip()
                .toUpperCase(Locale.ROOT);
    }

    private static String columnName(int index) {
        var name = new StringBuilder();
        for (int number = index + 1; number > 0; number = (number - 1) / 26) {
            name.append((char) ('A' + (number - 1) % 26));
        }
        return name.reverse().toString();
    }

    public record Student(String id, String fullName, int row) {}
    public record Slot(String name, String column, int columnIndex) {}
    public record CellMatch(Student student, Slot slot, String address) {}
}
