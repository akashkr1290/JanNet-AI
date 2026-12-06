-- V3__gate.sql  (society database, NOT the platform database)
-- JanNet Society, Section 4 (Gate and visitors).
--
-- Runs inside every society's own database (jn_soc_<slug>) through
-- SocietyProvisioner, like V1 and V2. After it runs, the provisioner grants the
-- society's MySQL user SELECT, INSERT, UPDATE and DELETE on these new tables.
--
-- As in V2, people are not stored here: rows keep the platform user id and a
-- display-name snapshot. Visitors are not JanNet users; only what the guard
-- types is kept (name, optional mobile number, vehicle number, one optional
-- photo). No ID card scans. Gate rows and their photos are deleted after the
-- retention period (90 days by default, app.society.gate.retention-days).
--
-- Gate entry status flow:
--   WAITING (guard asked the flat) -> INSIDE (flat said yes, or the guard after a phone call)
--                                  -> DENIED (flat said no, or the guard turned them away)
--                                  -> PARCEL_AT_GATE (delivery left with the guard) -> PARCEL_COLLECTED
--                                  -> NO_ANSWER (nobody answered for 30 minutes; set by the sweep)
--   A pre-approval code or a resident's own vehicle goes straight to INSIDE.
--   INSIDE -> LEFT when the guard marks the exit.
-- approved_via says who let the person in: RESIDENT (in the app), PASS (code),
-- OWN_VEHICLE (registered resident vehicle), CALL (the guard phoned the flat).

CREATE TABLE resident_vehicles (
    vehicle_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    plate               VARCHAR(12)  NOT NULL,
    vehicle_type        VARCHAR(10)  NOT NULL DEFAULT 'CAR',
    note                VARCHAR(60)  NULL,
    added_by_user_id    BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_resident_vehicles_public_id UNIQUE (public_id),
    CONSTRAINT uq_resident_vehicles_plate UNIQUE (plate),
    CONSTRAINT chk_resident_vehicles_type CHECK (vehicle_type IN ('CAR', 'BIKE', 'OTHER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Residents'' own vehicles, plate is stored without spaces in capitals (UP32AB1234)';

CREATE INDEX idx_resident_vehicles_unit ON resident_vehicles (unit_public_id);

CREATE TABLE visitor_passes (
    pass_id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    code                CHAR(6)      NOT NULL,  -- 6 digits, made by the backend
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    created_by_user_id  BIGINT       NOT NULL,
    created_by_name     VARCHAR(120) NOT NULL,
    guest_name          VARCHAR(80)  NOT NULL,
    kind                VARCHAR(12)  NOT NULL DEFAULT 'GUEST',
    guest_count         TINYINT      NOT NULL DEFAULT 1,
    vehicle_plate       VARCHAR(12)  NULL,
    valid_from          TIMESTAMP    NOT NULL,
    valid_until         TIMESTAMP    NOT NULL,
    status              VARCHAR(12)  NOT NULL DEFAULT 'ACTIVE',
    used_at             TIMESTAMP    NULL,
    cancelled_at        TIMESTAMP    NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_visitor_passes_public_id UNIQUE (public_id),
    CONSTRAINT chk_visitor_passes_kind CHECK (kind IN ('GUEST', 'DELIVERY', 'CAB', 'SERVICE')),
    CONSTRAINT chk_visitor_passes_count CHECK (guest_count BETWEEN 1 AND 20),
    CONSTRAINT chk_visitor_passes_status CHECK (status IN ('ACTIVE', 'USED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT chk_visitor_passes_window CHECK (valid_until > valid_from)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One-time 6-digit codes a resident gives a guest, the guard enters the code at the gate';

-- A code is unique only among ACTIVE passes (the backend checks before saving);
-- this index makes that check and the guard's lookup fast.
CREATE INDEX idx_visitor_passes_code ON visitor_passes (code, status);
CREATE INDEX idx_visitor_passes_creator ON visitor_passes (created_by_user_id, created_at);
CREATE INDEX idx_visitor_passes_status_until ON visitor_passes (status, valid_until);

CREATE TABLE gate_entries (
    entry_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    kind                VARCHAR(12)  NOT NULL,
    visitor_name        VARCHAR(80)  NOT NULL,
    visitor_phone       VARCHAR(15)  NULL,
    guest_count         TINYINT      NOT NULL DEFAULT 1,
    vehicle_plate       VARCHAR(12)  NULL,
    vehicle_type        VARCHAR(10)  NULL,
    company             VARCHAR(60)  NULL,
    unit_public_id      CHAR(36)     NULL,
    unit_label          VARCHAR(40)  NULL,
    status              VARCHAR(20)  NOT NULL,
    approved_via        VARCHAR(12)  NULL,
    pass_id             BIGINT UNSIGNED NULL,
    photo_key           VARCHAR(255) NULL,
    guard_user_id       BIGINT       NOT NULL,
    guard_name          VARCHAR(120) NOT NULL,
    decided_by_user_id  BIGINT       NULL,
    decided_by_name     VARCHAR(120) NULL,
    decided_at          TIMESTAMP    NULL,
    guard_note          VARCHAR(200) NULL,
    entered_at          TIMESTAMP    NULL,
    exited_at           TIMESTAMP    NULL,
    collected_at        TIMESTAMP    NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uq_gate_entries_public_id UNIQUE (public_id),
    CONSTRAINT fk_gate_entries_pass
        FOREIGN KEY (pass_id) REFERENCES visitor_passes (pass_id)
        ON DELETE SET NULL,
    CONSTRAINT chk_gate_entries_kind CHECK (kind IN ('GUEST', 'DELIVERY', 'CAB', 'SERVICE', 'RESIDENT')),
    CONSTRAINT chk_gate_entries_status CHECK (status IN
        ('WAITING', 'INSIDE', 'LEFT', 'DENIED', 'NO_ANSWER', 'PARCEL_AT_GATE', 'PARCEL_COLLECTED')),
    CONSTRAINT chk_gate_entries_via CHECK (approved_via IS NULL OR approved_via IN
        ('RESIDENT', 'PASS', 'OWN_VEHICLE', 'CALL')),
    CONSTRAINT chk_gate_entries_vehicle_type CHECK (vehicle_type IS NULL OR vehicle_type IN ('CAR', 'BIKE', 'OTHER')),
    CONSTRAINT chk_gate_entries_count CHECK (guest_count BETWEEN 1 AND 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Gate register: every visitor and vehicle in and out, number shown as GE-<entry_id>';

CREATE INDEX idx_gate_entries_created ON gate_entries (created_at);
CREATE INDEX idx_gate_entries_status ON gate_entries (status, created_at);
CREATE INDEX idx_gate_entries_unit ON gate_entries (unit_public_id, created_at);
CREATE INDEX idx_gate_entries_plate ON gate_entries (vehicle_plate, status);

CREATE TABLE gate_blocklist (
    block_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    person_name         VARCHAR(80)  NULL,
    phone               VARCHAR(15)  NULL,
    vehicle_plate       VARCHAR(12)  NULL,
    reason              VARCHAR(200) NOT NULL,
    added_by_user_id    BIGINT       NOT NULL,
    is_active           BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    removed_at          TIMESTAMP    NULL,

    CONSTRAINT uq_gate_blocklist_public_id UNIQUE (public_id),
    CONSTRAINT chk_gate_blocklist_target CHECK (phone IS NOT NULL OR vehicle_plate IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='People or vehicles the Society Admin has blocked, matched by mobile number or vehicle number';

CREATE INDEX idx_gate_blocklist_phone ON gate_blocklist (phone, is_active);
CREATE INDEX idx_gate_blocklist_plate ON gate_blocklist (vehicle_plate, is_active);

CREATE TABLE sos_alerts (
    alert_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    raised_by_user_id   BIGINT       NOT NULL,
    raised_by_name      VARCHAR(120) NOT NULL,
    raised_by_role      VARCHAR(20)  NOT NULL,
    unit_label          VARCHAR(40)  NULL,
    message             VARCHAR(200) NULL,
    status              VARCHAR(12)  NOT NULL DEFAULT 'OPEN',
    acknowledged_by_name VARCHAR(120) NULL,
    acknowledged_at     TIMESTAMP    NULL,
    resolved_by_name    VARCHAR(120) NULL,
    resolved_at         TIMESTAMP    NULL,
    resolution_note     VARCHAR(200) NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_sos_alerts_public_id UNIQUE (public_id),
    CONSTRAINT chk_sos_alerts_status CHECK (status IN ('OPEN', 'ACKNOWLEDGED', 'RESOLVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Panic button alerts from residents and guards to the guard desk and Society Admin';

CREATE INDEX idx_sos_alerts_status ON sos_alerts (status, created_at);
