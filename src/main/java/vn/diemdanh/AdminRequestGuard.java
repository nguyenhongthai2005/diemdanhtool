package vn.diemdanh;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Set;

final class AdminRequestGuard extends OncePerRequestFilter {
    private static final Set<String> LIMITED_POSTS = Set.of("/login", "/admin/setup", "/admin/account/password");
    private static final long WINDOW = Duration.ofMinutes(1).toNanos();
    private final AdminAccounts accounts;
    private final LinkedHashMap<Peer, Attempts> attempts = new LinkedHashMap<>();

    AdminRequestGuard(AdminAccounts accounts) {
        this.accounts = accounts;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getServletPath();
        if ("POST".equals(request.getMethod()) && LIMITED_POSTS.contains(path)) {
            if (!allow(new Peer(path, request.getRemoteAddr()))) {
                response.sendRedirect(request.getContextPath() + pathForNotice(path) + "?limited");
                return;
            }
            if ("/login".equals(path) && tooLongForLogin(request)) {
                response.sendRedirect(request.getContextPath() + "/login?error");
                return;
            }
        }

        if (path.equals("/") || path.equals("/admin") || path.startsWith("/admin/") || path.startsWith("/preview/")) {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.getPrincipal() instanceof AdminAccounts.Principal principal
                    && !accounts.isCurrent(principal)) {
                new SecurityContextLogoutHandler().logout(request, response, authentication);
                response.sendRedirect(request.getContextPath() + "/login?expired");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static String pathForNotice(String path) {
        return "/admin/account/password".equals(path) ? "/admin/account" : path;
    }

    private static boolean tooLongForLogin(HttpServletRequest request) {
        String password = request.getParameter("password");
        String username = request.getParameter("username");
        return (username != null && username.length() > 64)
                || (password != null && password.getBytes(StandardCharsets.UTF_8).length > 72);
    }

    private synchronized boolean allow(Peer peer) {
        long now = System.nanoTime();
        attempts.values().removeIf(entry -> now - entry.startedAt() >= WINDOW);
        var existing = attempts.get(peer);
        if (existing != null && existing.count() >= 10) {
            return false;
        }
        if (existing == null && attempts.size() >= 1024) {
            attempts.pollFirstEntry();
        }
        attempts.put(peer, existing == null
                ? new Attempts(now, 1) : new Attempts(existing.startedAt(), existing.count() + 1));
        return true;
    }

    private record Peer(String path, String ip) {}
    private record Attempts(long startedAt, int count) {}
}
