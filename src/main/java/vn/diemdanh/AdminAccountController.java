package vn.diemdanh;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class AdminAccountController {
    private final AdminAccounts accounts;

    AdminAccountController(AdminAccounts accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/login")
    String login(@AuthenticationPrincipal AdminAccounts.Principal principal, Model model) {
        if (principal != null && accounts.isCurrent(principal)) {
            return "redirect:/admin";
        }
        model.addAttribute("setupAvailable", accounts.setupAvailable());
        return "admin-login";
    }

    @GetMapping("/admin/setup")
    String setup() {
        return accounts.setupAvailable() ? "admin-setup" : "redirect:/login";
    }

    @PostMapping("/admin/setup")
    String setup(@RequestParam String username, @RequestParam String code, @RequestParam String password,
                 @RequestParam String confirmation, Model model) {
        if (!accounts.setupAvailable()) {
            return "redirect:/login";
        }
        try {
            accounts.setup(username, code, password, confirmation);
            return "redirect:/login?created";
        } catch (IllegalArgumentException invalid) {
            model.addAttribute("error", invalid.getMessage());
            model.addAttribute("enteredUsername", username);
            return "admin-setup";
        }
    }

    @GetMapping("/admin/account")
    String account(@AuthenticationPrincipal AdminAccounts.Principal principal, Model model) {
        model.addAttribute("adminUsername", principal.getUsername());
        return "admin-account";
    }

    @PostMapping("/admin/account/password")
    String password(@AuthenticationPrincipal AdminAccounts.Principal principal, Authentication authentication,
                    @RequestParam String currentPassword, @RequestParam String password, @RequestParam String confirmation,
                    HttpServletRequest request, HttpServletResponse response, Model model) {
        try {
            accounts.changePassword(principal, currentPassword, password, confirmation);
        } catch (IllegalArgumentException invalid) {
            model.addAttribute("error", invalid.getMessage());
            return account(principal, model);
        }
        new SecurityContextLogoutHandler().logout(request, response, authentication);
        return "redirect:/login?passwordChanged";
    }
}
