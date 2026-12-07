-- V4__workforce_community.sql  (society database, NOT the platform database)
-- JanNet Society, Section 5 (Workers and community).
--
-- Runs inside every society's own database (jn_soc_<slug>) through
-- SocietyProvisioner, like V1 to V3. The provisioner then grants the society's
-- MySQL user SELECT, INSERT, UPDATE and DELETE on these new tables.
--
-- As before, people are not stored here: rows keep the platform user id and a
-- display-name snapshot. Daily help (maid, cook, driver) are not JanNet users;
-- only their name, mobile number, type and a 6-digit gate code are kept.
--
-- Location privacy: staff_locations only receives points while a worker is
-- on duty AND inside the society boundary (checked by the backend). Points are
-- deleted after 24 hours by the workforce sweep. Nobody else's location is
-- ever stored.
--
-- Duty flow:  started (SELF from the worker's phone, or GUARD at the gate)
--             -> ended (SELF, GUARD, or AUTO after 16 hours)
-- Daily help visit flow:  in (guard) -> out (guard, or AUTO after 14 hours)
-- Community post status:  VISIBLE | HELD (waiting for the Society Admin because
--                         the abuse/spam check flagged it) | HIDDEN (Society
--                         Admin hid it) | DELETED (author or Society Admin)

CREATE TABLE society_settings (
    setting_key         VARCHAR(40)  NOT NULL PRIMARY KEY,
    setting_value       VARCHAR(200) NOT NULL,
    updated_by_user_id  BIGINT       NULL,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Small per-society settings, for example the society boundary (geofence.lat, geofence.lng, geofence.radius_m)';

CREATE TABLE staff_duty (
    duty_id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id            CHAR(36)     NOT NULL,
    user_id              BIGINT       NOT NULL,
    membership_public_id CHAR(36)     NOT NULL,
    person_name          VARCHAR(120) NOT NULL,
    role                 VARCHAR(16)  NOT NULL,
    started_at           TIMESTAMP    NOT NULL,
    started_via          VARCHAR(8)   NOT NULL,
    started_by_name      VARCHAR(120) NULL,
    ended_at             TIMESTAMP    NULL,
    ended_via            VARCHAR(8)   NULL,
    ended_by_name        VARCHAR(120) NULL,
    created_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_staff_duty_public_id UNIQUE (public_id),
    CONSTRAINT chk_staff_duty_role CHECK (role IN ('WORKER', 'MAINTENANCE', 'GUARD')),
    CONSTRAINT chk_staff_duty_started_via CHECK (started_via IN ('SELF', 'GUARD')),
    CONSTRAINT chk_staff_duty_ended_via CHECK (ended_via IS NULL OR ended_via IN ('SELF', 'GUARD', 'AUTO')),
    CONSTRAINT chk_staff_duty_times CHECK (ended_at IS NULL OR ended_at >= started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One row per duty period of a staff member: the attendance register';

CREATE INDEX idx_staff_duty_user_open ON staff_duty (user_id, ended_at);
CREATE INDEX idx_staff_duty_started ON staff_duty (started_at);

CREATE TABLE staff_locations (
    location_id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    duty_id             BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT       NOT NULL,
    latitude            DECIMAL(9,6) NOT NULL,
    longitude           DECIMAL(9,6) NOT NULL,
    accuracy_m          SMALLINT UNSIGNED NULL,
    recorded_at         TIMESTAMP    NOT NULL,

    CONSTRAINT fk_staff_locations_duty FOREIGN KEY (duty_id) REFERENCES staff_duty (duty_id) ON DELETE CASCADE,
    CONSTRAINT chk_staff_locations_lat CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_staff_locations_lng CHECK (longitude BETWEEN -180 AND 180)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Worker location points, only on duty and inside the society, deleted after 24 hours';

CREATE INDEX idx_staff_locations_user_time ON staff_locations (user_id, recorded_at);
CREATE INDEX idx_staff_locations_time ON staff_locations (recorded_at);

CREATE TABLE daily_helpers (
    helper_id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    name                VARCHAR(80)  NOT NULL,
    phone               VARCHAR(15)  NOT NULL,
    kind                VARCHAR(10)  NOT NULL,
    gate_code           CHAR(6)      NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'ACTIVE',
    added_by_user_id    BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_daily_helpers_public_id UNIQUE (public_id),
    CONSTRAINT uq_daily_helpers_phone UNIQUE (phone),
    CONSTRAINT uq_daily_helpers_gate_code UNIQUE (gate_code),
    CONSTRAINT chk_daily_helpers_kind CHECK (kind IN ('MAID', 'COOK', 'DRIVER', 'NANNY', 'CLEANER', 'OTHER')),
    CONSTRAINT chk_daily_helpers_status CHECK (status IN ('ACTIVE', 'REMOVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Maids, cooks, drivers and other daily help, one row per mobile number, shared by the flats they work in';

CREATE TABLE daily_helper_units (
    helper_id           BIGINT UNSIGNED NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    added_by_user_id    BIGINT       NOT NULL,
    notify              TINYINT(1)   NOT NULL DEFAULT 1,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (helper_id, unit_public_id),
    CONSTRAINT fk_daily_helper_units_helper FOREIGN KEY (helper_id) REFERENCES daily_helpers (helper_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Which flats a daily help works in, notify = the flat is told when they come and go';

CREATE INDEX idx_daily_helper_units_unit ON daily_helper_units (unit_public_id);

CREATE TABLE daily_helper_visits (
    visit_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    helper_id           BIGINT UNSIGNED NOT NULL,
    in_at               TIMESTAMP    NOT NULL,
    in_by_name          VARCHAR(120) NOT NULL,
    out_at              TIMESTAMP    NULL,
    out_by_name         VARCHAR(120) NULL,

    CONSTRAINT fk_daily_helper_visits_helper FOREIGN KEY (helper_id) REFERENCES daily_helpers (helper_id) ON DELETE CASCADE,
    CONSTRAINT chk_daily_helper_visits_times CHECK (out_at IS NULL OR out_at >= in_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Gate in and out of daily help: the attendance register for monthly pay';

CREATE INDEX idx_daily_helper_visits_helper_in ON daily_helper_visits (helper_id, in_at);
CREATE INDEX idx_daily_helper_visits_open ON daily_helper_visits (out_at, in_at);

CREATE TABLE community_posts (
    post_id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    kind                VARCHAR(8)   NOT NULL,
    title               VARCHAR(140) NULL,
    body                VARCHAR(2000) NOT NULL,
    author_user_id      BIGINT       NOT NULL,
    author_name         VARCHAR(120) NOT NULL,
    author_unit_label   VARCHAR(40)  NULL,
    status              VARCHAR(8)   NOT NULL DEFAULT 'VISIBLE',
    moderation_reason   VARCHAR(200) NULL,
    pinned              TINYINT(1)   NOT NULL DEFAULT 0,
    poll_closes_at      TIMESTAMP    NULL,
    comment_count       INT UNSIGNED NOT NULL DEFAULT 0,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uq_community_posts_public_id UNIQUE (public_id),
    CONSTRAINT chk_community_posts_kind CHECK (kind IN ('POST', 'POLL', 'NOTICE')),
    CONSTRAINT chk_community_posts_status CHECK (status IN ('VISIBLE', 'HELD', 'HIDDEN', 'DELETED')),
    CONSTRAINT chk_community_posts_poll CHECK ((kind = 'POLL') = (poll_closes_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Community board: notices (Society Admin), posts and polls (members)';

CREATE INDEX idx_community_posts_feed ON community_posts (status, pinned, created_at);
CREATE INDEX idx_community_posts_author ON community_posts (author_user_id, created_at);

CREATE TABLE community_poll_options (
    option_id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    post_id             BIGINT UNSIGNED NOT NULL,
    position            TINYINT      NOT NULL,
    label               VARCHAR(80)  NOT NULL,

    CONSTRAINT fk_community_poll_options_post FOREIGN KEY (post_id) REFERENCES community_posts (post_id) ON DELETE CASCADE,
    CONSTRAINT uq_community_poll_options_position UNIQUE (post_id, position),
    CONSTRAINT chk_community_poll_options_position CHECK (position BETWEEN 1 AND 6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='2 to 6 options of a poll';

CREATE TABLE community_votes (
    post_id             BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT       NOT NULL,
    option_id           BIGINT UNSIGNED NOT NULL,
    voted_at            TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (post_id, user_id),
    CONSTRAINT fk_community_votes_post FOREIGN KEY (post_id) REFERENCES community_posts (post_id) ON DELETE CASCADE,
    CONSTRAINT fk_community_votes_option FOREIGN KEY (option_id) REFERENCES community_poll_options (option_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One vote per member per poll, changing the vote updates the row';

CREATE INDEX idx_community_votes_option ON community_votes (option_id);

CREATE TABLE community_comments (
    comment_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    post_id             BIGINT UNSIGNED NOT NULL,
    author_user_id      BIGINT       NOT NULL,
    author_name         VARCHAR(120) NOT NULL,
    author_unit_label   VARCHAR(40)  NULL,
    body                VARCHAR(500) NOT NULL,
    status              VARCHAR(8)   NOT NULL DEFAULT 'VISIBLE',
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_community_comments_public_id UNIQUE (public_id),
    CONSTRAINT fk_community_comments_post FOREIGN KEY (post_id) REFERENCES community_posts (post_id) ON DELETE CASCADE,
    CONSTRAINT chk_community_comments_status CHECK (status IN ('VISIBLE', 'HELD', 'HIDDEN', 'DELETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Comments on posts, notices and polls';

CREATE INDEX idx_community_comments_post ON community_comments (post_id, created_at);
CREATE INDEX idx_community_comments_author ON community_comments (author_user_id, created_at);
