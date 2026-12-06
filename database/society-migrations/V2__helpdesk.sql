-- V2__helpdesk.sql  (society database, NOT the platform database)
-- JanNet Society, Section 3 (Helpdesk complaints).
--
-- Runs inside every society's own database (jn_soc_<slug>) through
-- SocietyProvisioner, like V1. After it runs, the provisioner grants the
-- society's MySQL user SELECT, INSERT, UPDATE and DELETE on these new tables.
--
-- People are not stored here. A complaint keeps the platform user id and the
-- membership public id of the resident and the worker, plus a display-name
-- snapshot, so the society database never needs to read the platform database.
--
-- Status flow:
--   NEEDS_CATEGORY (AI not sure) -> OPEN (category known) -> ASSIGNED -> IN_PROGRESS
--   -> RESOLVED (worker, after photo) -> CLOSED (resident, or automatically after 3 days)
--   RESOLVED -> ASSIGNED again when the resident reopens it.
--   NEEDS_CATEGORY / OPEN -> CANCELLED when the resident withdraws it.
-- The backend keeps category_code set for every status except NEEDS_CATEGORY
-- and CANCELLED (not a CHECK: MySQL forbids CHECKs on foreign key columns
-- that other rules may change).

CREATE TABLE helpdesk_categories (
    code         VARCHAR(30)  NOT NULL PRIMARY KEY,
    name         VARCHAR(60)  NOT NULL,
    sla_hours    INT          NOT NULL,
    sort_order   INT          NOT NULL DEFAULT 0,
    is_active    BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT chk_helpdesk_categories_sla CHECK (sla_hours BETWEEN 1 AND 720)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Helpdesk categories and their time limit (hours) before escalation';

-- Default list (design draft). The same codes are used by the AI service.
INSERT INTO helpdesk_categories (code, name, sla_hours, sort_order) VALUES
    ('PLUMBING',   'Plumbing',     24, 10),
    ('ELECTRICAL', 'Electrical',   24, 20),
    ('LIFT',       'Lift',          8, 30),
    ('CLEANING',   'Cleaning',     24, 40),
    ('SECURITY',   'Security',      4, 50),
    ('PARKING',    'Parking',      48, 60),
    ('WATER',      'Water supply', 12, 70),
    ('OTHER',      'Other',        72, 80);

CREATE TABLE worker_trades (
    membership_public_id CHAR(36)    NOT NULL,
    category_code        VARCHAR(30) NOT NULL,
    created_at           TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (membership_public_id, category_code),
    CONSTRAINT fk_worker_trades_category
        FOREIGN KEY (category_code) REFERENCES helpdesk_categories (code)
        ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Which categories a WORKER membership handles (set by the Society Admin)';

CREATE INDEX idx_worker_trades_category ON worker_trades (category_code);

CREATE TABLE complaints (
    complaint_id                    BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id                       CHAR(36)        NOT NULL,
    unit_public_id                  CHAR(36)        NOT NULL,
    unit_label                      VARCHAR(40)     NOT NULL,
    location_type                   VARCHAR(10)     NOT NULL,
    raised_by_user_id               BIGINT          NOT NULL,
    raised_by_membership_public_id  CHAR(36)        NOT NULL,
    raised_by_name                  VARCHAR(120)    NOT NULL,
    description                     VARCHAR(2000)   NOT NULL,
    status                          VARCHAR(20)     NOT NULL,
    category_code                   VARCHAR(30)     NULL,
    category_source                 VARCHAR(10)     NULL,
    ai_category                     VARCHAR(30)     NULL,
    ai_confidence                   DECIMAL(4,3)    NULL,
    ai_summary                      VARCHAR(300)    NULL,
    ai_fallback_reason              VARCHAR(120)    NULL,
    assigned_worker_membership_id   CHAR(36)        NULL,
    assigned_worker_user_id         BIGINT          NULL,
    assigned_worker_name            VARCHAR(120)    NULL,
    assigned_by_user_id             BIGINT          NULL,
    assigned_at                     TIMESTAMP       NULL,
    started_at                      TIMESTAMP       NULL,
    resolved_at                     TIMESTAMP       NULL,
    resolution_note                 VARCHAR(1000)   NULL,
    closed_at                       TIMESTAMP       NULL,
    closed_by                       VARCHAR(10)     NULL,
    due_at                          TIMESTAMP       NULL,
    escalated_at                    TIMESTAMP       NULL,
    reopen_count                    INT             NOT NULL DEFAULT 0,
    rating                          TINYINT         NULL,
    rating_comment                  VARCHAR(500)    NULL,
    created_at                      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uq_complaints_public_id UNIQUE (public_id),
    CONSTRAINT fk_complaints_category
        FOREIGN KEY (category_code) REFERENCES helpdesk_categories (code),
    CONSTRAINT chk_complaints_location CHECK (location_type IN ('FLAT', 'COMMON')),
    CONSTRAINT chk_complaints_status CHECK (status IN
        ('NEEDS_CATEGORY', 'OPEN', 'ASSIGNED', 'IN_PROGRESS', 'RESOLVED', 'CLOSED', 'CANCELLED')),
    CONSTRAINT chk_complaints_category_source CHECK (category_source IS NULL OR category_source IN ('AI', 'STAFF')),
    CONSTRAINT chk_complaints_closed_by CHECK (closed_by IS NULL OR closed_by IN ('RESIDENT', 'AUTO')),
    CONSTRAINT chk_complaints_rating CHECK (rating IS NULL OR rating BETWEEN 1 AND 5),
    CONSTRAINT chk_complaints_ai_confidence CHECK (ai_confidence IS NULL OR ai_confidence BETWEEN 0 AND 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Helpdesk complaints of this society; number shown as HD-<complaint_id>';

CREATE INDEX idx_complaints_status_created ON complaints (status, created_at);
CREATE INDEX idx_complaints_raised_by ON complaints (raised_by_user_id, created_at);
CREATE INDEX idx_complaints_worker_status ON complaints (assigned_worker_user_id, status);
CREATE INDEX idx_complaints_due ON complaints (status, due_at);
CREATE INDEX idx_complaints_resolved ON complaints (status, resolved_at);

CREATE TABLE complaint_media (
    media_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    complaint_id        BIGINT UNSIGNED NOT NULL,
    kind                VARCHAR(10)     NOT NULL,
    storage_key         VARCHAR(255)    NOT NULL,
    content_type        VARCHAR(50)     NOT NULL,
    size_bytes          INT             NOT NULL,
    uploaded_by_user_id BIGINT          NOT NULL,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_complaint_media_complaint
        FOREIGN KEY (complaint_id) REFERENCES complaints (complaint_id)
        ON DELETE CASCADE,
    CONSTRAINT chk_complaint_media_kind CHECK (kind IN ('BEFORE', 'AFTER')),
    CONSTRAINT chk_complaint_media_size CHECK (size_bytes > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Photo keys only (bytes live in storage); BEFORE from the resident, AFTER from the worker';

CREATE INDEX idx_complaint_media_complaint ON complaint_media (complaint_id, kind);

CREATE TABLE complaint_events (
    event_id        BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    complaint_id    BIGINT UNSIGNED NOT NULL,
    actor_user_id   BIGINT          NULL,
    actor_role      VARCHAR(20)     NOT NULL,
    event_type      VARCHAR(30)     NOT NULL,
    from_status     VARCHAR(20)     NULL,
    to_status       VARCHAR(20)     NULL,
    note            VARCHAR(500)    NULL,
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_complaint_events_complaint
        FOREIGN KEY (complaint_id) REFERENCES complaints (complaint_id)
        ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='History of a complaint (who did what, when); actor_user_id NULL = system job';

CREATE INDEX idx_complaint_events_complaint ON complaint_events (complaint_id, event_id);
