package vn.diemdanh;

import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@Controller
class SheetPreviewController {
    private static final String SESSION_LAYOUT = "sheetPreviewLayout";
    private final PreviewRoster roster;

    SheetPreviewController(PreviewRoster roster) {
        this.roster = roster;
    }

    @GetMapping("/")
    String index(HttpSession session, Model model) {
        return page(session, model);
    }

    @PostMapping("/preview/import")
    String importCsv(@RequestParam("file") MultipartFile file, HttpSession session, Model model) {
        if (file.isEmpty()) {
            model.addAttribute("importError", "Hãy chọn file CSV xuất từ Google Sheets.");
        } else if (file.getSize() > 1_048_576) {
            model.addAttribute("importError", "File CSV vượt quá 1 MB.");
        } else {
            try {
                SheetLayout layout = SheetLayout.read(file.getInputStream());
                session.setAttribute(SESSION_LAYOUT, layout);
                return "redirect:/";
            } catch (IllegalArgumentException invalidLayout) {
                model.addAttribute("importError", invalidLayout.getMessage());
            } catch (IOException invalidCsv) {
                model.addAttribute("importError", "Không đọc được CSV. Hãy xuất lại tab dưới định dạng CSV UTF-8.");
            }
        }
        return page(session, model);
    }

    @PostMapping("/preview/reset")
    String reset(HttpSession session) {
        session.removeAttribute(SESSION_LAYOUT);
        return "redirect:/";
    }

    @PostMapping("/preview/find")
    String find(@RequestParam String studentId, @RequestParam String fullName, @RequestParam String slot,
                HttpSession session, Model model) {
        model.addAttribute("studentId", studentId);
        model.addAttribute("fullName", fullName);
        model.addAttribute("selectedSlot", slot);
        try {
            model.addAttribute("match", layout(session).findCell(studentId, fullName, slot));
        } catch (IllegalArgumentException invalidInput) {
            model.addAttribute("lookupError", invalidInput.getMessage());
        }
        return page(session, model);
    }

    private String page(HttpSession session, Model model) {
        SheetLayout layout = layout(session);
        model.addAttribute("slots", layout.slots());
        model.addAttribute("studentCount", layout.students().size());
        model.addAttribute("sample", roster.isSample(layout));
        model.addAttribute("sourceLabel", roster.isSample(layout) ? "Dữ liệu mẫu"
                : layout == roster.current() ? "Google Sheet của bạn" : "CSV đã nạp");
        model.addAttribute("hasImportedCsv", session.getAttribute(SESSION_LAYOUT) != null);
        model.addAttribute("googleReadError", roster.isSample(layout) ? roster.readError() : null);
        return "sheet-preview";
    }

    private SheetLayout layout(HttpSession session) {
        if (session.getAttribute(SESSION_LAYOUT) instanceof SheetLayout imported) {
            return imported;
        }
        return roster.current();
    }
}
