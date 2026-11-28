CREATE TABLE IF NOT EXISTS attendance_scope (
    scope_key VARCHAR(255) COLLATE utf8mb4_bin PRIMARY KEY
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS attendance_session (
    session_id CHAR(36) CHARACTER SET ascii PRIMARY KEY,
    scope_key VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    slot VARCHAR(10) NOT NULL,
    latitude DOUBLE NOT NULL,
    longitude DOUBLE NOT NULL,
    radius INT NOT NULL,
    public_origin VARCHAR(253) NOT NULL,
    opened_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    closed_at DATETIME(6),
    INDEX attendance_session_active (scope_key, closed_at, ends_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS attendance_browser (
    session_id CHAR(36) CHARACTER SET ascii NOT NULL,
    browser_id CHAR(36) CHARACTER SET ascii NOT NULL,
    student_key VARCHAR(150) COLLATE utf8mb4_bin,
    PRIMARY KEY (session_id, browser_id),
    CONSTRAINT attendance_browser_session FOREIGN KEY (session_id) REFERENCES attendance_session(session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS attendance_check_in (
    check_in_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    scope_key VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    session_id CHAR(36) CHARACTER SET ascii NOT NULL,
    slot VARCHAR(10) NOT NULL,
    student_key VARCHAR(150) COLLATE utf8mb4_bin NOT NULL,
    student_id VARCHAR(150) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    address VARCHAR(255) NOT NULL,
    checked_in_at DATETIME(6) NOT NULL,
    status VARCHAR(10) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6),
    claim_token CHAR(36) CHARACTER SET ascii,
    claim_until DATETIME(6),
    UNIQUE KEY attendance_check_in_once (scope_key, slot, student_key),
    INDEX attendance_check_in_due (scope_key, status, next_attempt_at),
    CONSTRAINT attendance_check_in_session FOREIGN KEY (session_id) REFERENCES attendance_session(session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS attendance_roster_cache (
    scope_key VARCHAR(255) COLLATE utf8mb4_bin PRIMARY KEY,
    snapshot MEDIUMTEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS admin_account (
    account_id TINYINT PRIMARY KEY,
    username VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    password_hash VARCHAR(100) CHARACTER SET ascii NOT NULL,
    credentials_version BIGINT NOT NULL DEFAULT 1,
    CHECK (account_id = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
