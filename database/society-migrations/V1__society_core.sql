-- V1__society_core.sql  (society database, NOT the platform database)
-- JanNet Society, Section 1 (Foundation).
--
-- These migrations run inside EVERY society's own database (jn_soc_<slug>),
-- never in the platform database. The backend's SocietyProvisioner runs them
-- with the provisioner account when a society is created, and again for all
-- societies when a new migration is added. The application itself connects
-- with the society's own MySQL user, which only has SELECT, INSERT, UPDATE and
-- DELETE on this one database.
--
-- Structure: society -> block (optional) -> unit -> members (members are in
-- the platform database's society_memberships, linked by units.public_id).

CREATE TABLE blocks (
    block_id     BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id    CHAR(36)        NOT NULL,
    name         VARCHAR(60)     NOT NULL,
    kind         VARCHAR(20)     NOT NULL DEFAULT 'TOWER',
    sort_order   INT             NOT NULL DEFAULT 0,
    created_at   TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uq_blocks_public_id UNIQUE (public_id),
    CONSTRAINT uq_blocks_name UNIQUE (name),
    CONSTRAINT chk_blocks_kind CHECK (kind IN ('TOWER', 'PHASE', 'LANE', 'OTHER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Optional grouping of units: a tower, phase or lane';

CREATE TABLE units (
    unit_id      BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id    CHAR(36)        NOT NULL,
    block_id     BIGINT UNSIGNED NULL,
    label        VARCHAR(40)     NOT NULL,
    unit_type    VARCHAR(20)     NOT NULL DEFAULT 'FLAT',
    floor        SMALLINT        NULL,
    is_active    BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uq_units_public_id UNIQUE (public_id),
    CONSTRAINT uq_units_label UNIQUE (label),
    CONSTRAINT fk_units_block
        FOREIGN KEY (block_id) REFERENCES blocks (block_id)
        ON DELETE RESTRICT,
    CONSTRAINT chk_units_type CHECK (unit_type IN ('FLAT', 'VILLA', 'SHOP', 'OTHER')),
    CONSTRAINT chk_units_floor CHECK (floor IS NULL OR floor BETWEEN -5 AND 200)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='A flat, villa or shop; residents join a unit';

CREATE INDEX idx_units_block ON units (block_id);
