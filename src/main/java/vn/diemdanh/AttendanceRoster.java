package vn.diemdanh;

import java.util.Set;

record AttendanceRoster(SheetLayout layout, Set<String> checkedCells, Source source) {
    boolean isChecked(SheetLayout.Student student, SheetLayout.Slot slot) {
        return checkedCells.contains(slot.column() + student.row());
    }

    public record Source(String fileTitle, String tabTitle, String url) {}
}
