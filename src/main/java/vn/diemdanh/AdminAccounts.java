package vn.diemdanh;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
class AdminAccounts implements UserDetailsService {
    private static final Pattern USERNAME = Pattern.compile("[a-z0-9._-]{3,32}");
    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final byte[] setupCode;

    AdminAccounts(JdbcTemplate db, PasswordEncoder passwords,
                  @Value("${attendance.admin.setup-code:}") String setupCode) {
        this.db = db;
        this.passwords = passwords;
        this.setupCode = setupCode.strip().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public Principal loadUserByUsername(String username) {
        var account = find(normalize(username));
        if (account == null) {
            throw new UsernameNotFoundException("Admin account not found");
        }
        return new Principal(account);
    }

    boolean needsSetup() {
        return !Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM admin_account WHERE account_id = 1)", Boolean.class));
    }

    boolean setupAvailable() {
        return setupCode.length >= 24 && needsSetup();
    }

    void setup(String username, String code, String password, String confirmation) {
        if (setupCode.length < 24 || code.length() > 128
                || !MessageDigest.isEqual(setupCode, code.strip().getBytes(StandardCharsets.UTF_8))) {
            throw new IllegalArgumentException("Mã thiết lập không hợp lệ.");
        }
        String name = normalize(username);
        if (!USERNAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Tên đăng nhập dùng 3–32 ký tự, gồm chữ thường, số, dấu chấm, gạch ngang hoặc gạch dưới.");
        }
        checkPassword(password, confirmation);
        try {
            db.update("INSERT INTO admin_account (account_id, username, password_hash) VALUES (1, ?, ?)",
                    name, passwords.encode(password));
        } catch (DuplicateKeyException existing) {
            throw new IllegalArgumentException("Tài khoản Admin đã được tạo. Hãy dùng trang đăng nhập.");
        }
    }

    boolean isCurrent(Principal principal) {
        return Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM admin_account
                               WHERE account_id = 1 AND username = ? AND credentials_version = ?)
                """, Boolean.class, principal.getUsername(), principal.version()));
    }

    void changePassword(Principal principal, String current, String next, String confirmation) {
        var account = find(principal.getUsername());
        if (account == null || account.version() != principal.version()
                || current.getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(current, account.hash())) {
            throw new IllegalArgumentException("Mật khẩu hiện tại chưa đúng hoặc phiên đăng nhập đã hết hiệu lực.");
        }
        checkPassword(next, confirmation);
        if (passwords.matches(next, account.hash())) {
            throw new IllegalArgumentException("Hãy chọn mật khẩu mới khác mật khẩu hiện tại.");
        }
        int updated = db.update("""
                UPDATE admin_account SET password_hash = ?, credentials_version = credentials_version + 1
                WHERE account_id = 1 AND credentials_version = ?
                """, passwords.encode(next), principal.version());
        if (updated != 1) {
            throw new IllegalArgumentException("Mật khẩu vừa được thay đổi. Hãy đăng nhập lại.");
        }
    }

    private Account find(String username) {
        return db.query("""
                SELECT username, password_hash, credentials_version FROM admin_account
                WHERE account_id = 1 AND username = ?
                """, (row, index) -> new Account(row.getString(1), row.getString(2), row.getLong(3)), username)
                .stream().findFirst().orElse(null);
    }

    private static void checkPassword(String password, String confirmation) {
        if (password.isBlank() || password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Mật khẩu cần ít nhất 12 ký tự và tối đa 72 byte.");
        }
        if (!password.equals(confirmation)) {
            throw new IllegalArgumentException("Mật khẩu xác nhận chưa khớp.");
        }
    }

    private static String normalize(String username) {
        return username.strip().toLowerCase(Locale.ROOT);
    }

    private record Account(String username, String hash, long version) {}

    static final class Principal extends User {
        private final long version;

        private Principal(Account account) {
            super(account.username(), account.hash(), List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
            version = account.version();
        }

        long version() {
            return version;
        }
    }
}
