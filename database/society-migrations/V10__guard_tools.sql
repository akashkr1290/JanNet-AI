-- V10__guard_tools.sql  (society database, NOT the platform database)
-- JanNet Society: what the guard needs besides the gate register.
--
-- gate_entries.visit_id: one person who came for several flats at once (a
-- delivery for A-103 and B-204). Each flat has its own row and answers for
-- itself; marking one of them out marks all of them out.
--
-- guard_reports: "the back gate lock is broken", with one optional photo, for
-- the Society Admin. Status: OPEN -> DONE (Society Admin)
--
-- guard_handovers: the note for the next guard, with how many visitors and
-- parcels were still open at that moment.
--
-- round_points / guard_rounds / round_scans: the Society Admin prints a QR code
-- for every point; the guard scans them on a round. point_name is copied, so a
-- finished round stays readable when a point is removed.

ALTER TABLE gate_entries
    ADD COLUMN visit_id CHAR(36) NULL AFTER pass_id;

CREATE INDEX idx_gate_entries_visit ON gate_entries (visit_id);
CREATE INDEX idx_gate_entries_phone ON gate_entries (visitor_phone, created_at);

CREATE TABLE guard_reports (
    report_id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    place               VARCHAR(80)  NULL,
    words               VARCHAR(500) NOT NULL,
    photo_key           VARCHAR(500) NULL,
    status              VARCHAR(6)   NOT NULL DEFAULT 'OPEN',
    created_by_user_id  BIGINT       NOT NULL,
    created_by_name     VARCHAR(120) NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_by_name      VARCHAR(120) NULL,
    closed_note         VARCHAR(200) NULL,
    closed_at           TIMESTAMP    NULL,

    CONSTRAINT uq_guard_reports_public_id UNIQUE (public_id),
    CONSTRAINT chk_guard_reports_status CHECK (status IN ('OPEN', 'DONE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Things a guard reports to the Society Admin';

CREATE INDEX idx_guard_reports_status ON guard_reports (status, created_at);

CREATE TABLE guard_handovers (
    handover_id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    note                VARCHAR(300) NULL,
    waiting_count       INT UNSIGNED NOT NULL,
    inside_count        INT UNSIGNED NOT NULL,
    parcel_count        INT UNSIGNED NOT NULL,
    created_by_user_id  BIGINT       NOT NULL,
    created_by_name     VARCHAR(120) NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    seen_by_name        VARCHAR(120) NULL,
    seen_at             TIMESTAMP    NULL,

    CONSTRAINT uq_guard_handovers_public_id UNIQUE (public_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='End of a guard shift: what is still open and a note for the next guard';

CREATE INDEX idx_guard_handovers_created ON guard_handovers (created_at);

CREATE TABLE round_points (
    point_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    name                VARCHAR(60)  NOT NULL,
    token               CHAR(16)     NOT NULL,
    is_active           TINYINT(1)   NOT NULL DEFAULT 1,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_round_points_public_id UNIQUE (public_id),
    CONSTRAINT uq_round_points_token UNIQUE (token)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Places a guard passes on a round; token is inside the printed QR code';

CREATE TABLE guard_rounds (
    round_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    guard_user_id       BIGINT       NOT NULL,
    guard_name          VARCHAR(120) NOT NULL,
    started_at          TIMESTAMP    NOT NULL,
    ended_at            TIMESTAMP    NULL,
    points_total        INT UNSIGNED NOT NULL,

    CONSTRAINT uq_guard_rounds_public_id UNIQUE (public_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One walk of a guard past the round points';

CREATE INDEX idx_guard_rounds_guard ON guard_rounds (guard_user_id, started_at);
CREATE INDEX idx_guard_rounds_started ON guard_rounds (started_at);

CREATE TABLE round_scans (
    round_id            BIGINT UNSIGNED NOT NULL,
    point_id            BIGINT UNSIGNED NOT NULL,
    point_name          VARCHAR(60)  NOT NULL,
    scanned_at          TIMESTAMP    NOT NULL,

    PRIMARY KEY (round_id, point_id),
    CONSTRAINT fk_round_scans_round FOREIGN KEY (round_id) REFERENCES guard_rounds (round_id) ON DELETE CASCADE,
    CONSTRAINT fk_round_scans_point FOREIGN KEY (point_id) REFERENCES round_points (point_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Which points were scanned on a round';
