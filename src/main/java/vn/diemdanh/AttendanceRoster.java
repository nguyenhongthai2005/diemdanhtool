package vn.diemdanh;

import java.util.Set;

record AttendanceRoster(SheetLayout layout, Set<String> checkedCells, Source source, Set<String> uncheckedCells) {
    AttendanceRoster {
        uncheckedCells = uncheckedCells == null ? Set.of() : Set.copyOf(uncheckedCells);
    }

    boolean isChecked(SheetLayout.Student student, SheetLayout.Slot slot) {
        return checkedCells.contains(slot.column() + student.row());
    }

    boolean isUnchecked(String studentKey, String slotName) {
        var student = layout.students().get(studentKey);
        return student != null && layout.slots().stream()
                .filter(slot -> slot.name().equals(slotName))
                .anyMatch(slot -> uncheckedCells.contains(slot.column() + student.row()));
    }

    public record Source(String fileTitle, String tabTitle, String url) {}
}
