-- V39__societies_and_memberships.sql
-- JanNet Society, Section 1 (Foundation).
--
-- This (platform) database only holds what is needed BEFORE a person enters
-- a society: the list of societies and who belongs to which one. Everything
-- inside a society (blocks, flats, complaints, visitors, workers) lives in
-- that society's OWN database (jn_soc_<slug>), created by the backend's
-- SocietyProvisioner with its own MySQL user, so one society's connection can
-- never read another society's data. See database/society-migrations/.
--
-- unit_public_id / unit_label point at a unit in the society's own database.
-- There is deliberately no foreign key across databases.

CREATE TABLE societies (
    society_id      BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id       CHAR(36)        NOT NULL,
    name            VARCHAR(150)    NOT NULL,
    slug            VARCHAR(24)     NOT NULL,
    db_name         VARCHAR(40)     NOT NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'PROVISIONING',
    address_line    VARCHAR(255)    NULL,
    city            VARCHAR(100)    NULL,
    state           VARCHAR(100)    NULL,
    pincode         VARCHAR(6)      NULL,
    latitude        DECIMAL(9,6)    NULL,
    longitude       DECIMAL(9,6)    NULL,
    created_by      BIGINT UNSIGNED NOT NULL,
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uq_societies_public_id UNIQUE (public_id),
    CONSTRAINT uq_societies_slug UNIQUE (slug),
    CONSTRAINT uq_societies_db_name UNIQUE (db_name),
    CONSTRAINT fk_societies_created_by
        FOREIGN KEY (created_by) REFERENCES users (user_id)
        ON DELETE RESTRICT,
    CONSTRAINT chk_societies_status CHECK (status IN ('PROVISIONING', 'ACTIVE', 'SUSPENDED')),
    CONSTRAINT chk_societies_slug CHECK (REGEXP_LIKE(slug, '^[a-z][a-z0-9_]{2,23}$', 'c')),
    CONSTRAINT chk_societies_pincode CHECK (pincode IS NULL OR REGEXP_LIKE(pincode, '^[1-9][0-9]{5}$')),
    CONSTRAINT chk_societies_latitude CHECK (latitude IS NULL OR latitude BETWEEN -90 AND 90),
    CONSTRAINT chk_societies_longitude CHECK (longitude IS NULL OR longitude BETWEEN -180 AND 180)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='JanNet Society: one row per society; its data lives in its own database db_name';

CREATE TABLE society_memberships (
    membership_id   BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id       CHAR(36)        NOT NULL,
    society_id      BIGINT UNSIGNED NOT NULL,
    user_id         BIGINT UNSIGNED NOT NULL,
    role            VARCHAR(20)     NOT NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    unit_public_id  CHAR(36)        NULL,
    unit_label      VARCHAR(40)     NULL,
    decided_by      BIGINT UNSIGNED NULL,
    decided_at      TIMESTAMP       NULL,
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uq_society_memberships_public_id UNIQUE (public_id),
    CONSTRAINT fk_society_memberships_society
        FOREIGN KEY (society_id) REFERENCES societies (society_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_society_memberships_user
        FOREIGN KEY (user_id) REFERENCES users (user_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_society_memberships_decided_by
        FOREIGN KEY (decided_by) REFERENCES users (user_id)
        ON DELETE SET NULL,
    CONSTRAINT chk_society_memberships_role CHECK (role IN
        ('SOCIETY_ADMIN', 'MAINTENANCE', 'WORKER', 'GUARD', 'OWNER', 'TENANT', 'FAMILY')),
    CONSTRAINT chk_society_memberships_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'REMOVED')),
    -- Residents (owner, tenant, family) always belong to a unit; staff never do.
    CONSTRAINT chk_society_memberships_unit CHECK (
        (role IN ('OWNER', 'TENANT', 'FAMILY') AND unit_public_id IS NOT NULL)
        OR (role IN ('SOCIETY_ADMIN', 'MAINTENANCE', 'WORKER', 'GUARD') AND unit_public_id IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='JanNet Society: who belongs to which society, in which role, and their approval state';

CREATE INDEX idx_society_memberships_user ON society_memberships (user_id, status);
CREATE INDEX idx_society_memberships_society ON society_memberships (society_id, status);
