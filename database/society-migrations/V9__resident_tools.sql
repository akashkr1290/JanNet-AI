-- V9__resident_tools.sql  (society database, NOT the platform database)
-- JanNet Society: what residents asked for besides visitors and complaints.
--
-- visitor_passes.is_regular: the code opens the gate every time until
-- valid_until (parents, a tutor); used_at is the last time.
--
-- daily_helper_units.day_rate: rupees a flat pays for one day, to work out the
-- month's pay. The app only shows the sum; no money moves here.
--
-- expected_deliveries: "Swiggy comes today, let in" said before it comes. The
-- first delivery of that company for the flat on that Indian day uses it up.
-- Status:  OPEN -> USED (gate) | CANCELLED (resident)
--
-- move_requests: moving in or out, decided by the Society Admin; the guards
-- see approved ones on the day. Status: WAITING -> APPROVED | REFUSED | CANCELLED
--
-- amenity_bookings: hours are Indian time. "taken" is 1 only while booked, so
-- the unique key lets one flat have a slot and keeps cancelled rows.

ALTER TABLE visitor_passes
    ADD COLUMN is_regular TINYINT(1) NOT NULL DEFAULT 0 AFTER valid_until;

ALTER TABLE daily_helper_units
    ADD COLUMN day_rate INT UNSIGNED NULL AFTER notify;

CREATE TABLE expected_deliveries (
    delivery_id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    company             VARCHAR(60)  NOT NULL,
    expected_on         DATE         NOT NULL,
    decision            VARCHAR(14)  NOT NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'OPEN',
    created_by_user_id  BIGINT       NOT NULL,
    created_by_name     VARCHAR(120) NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    used_at             TIMESTAMP    NULL,

    CONSTRAINT uq_expected_deliveries_public_id UNIQUE (public_id),
    CONSTRAINT chk_expected_deliveries_decision CHECK (decision IN ('LET_IN', 'LEAVE_AT_GATE')),
    CONSTRAINT chk_expected_deliveries_status CHECK (status IN ('OPEN', 'USED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Deliveries a flat answered before they come';

CREATE INDEX idx_expected_deliveries_unit ON expected_deliveries (unit_public_id, status, expected_on);

CREATE TABLE society_contacts (
    contact_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    name                VARCHAR(80)  NOT NULL,
    phone               VARCHAR(15)  NOT NULL,
    note                VARCHAR(80)  NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_society_contacts_public_id UNIQUE (public_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Numbers everybody in the society may call, kept by the Society Admin';

CREATE TABLE move_requests (
    move_id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    direction           VARCHAR(4)   NOT NULL,
    move_on             DATE         NOT NULL,
    day_part            VARCHAR(10)  NOT NULL,
    vehicle_plate       VARCHAR(12)  NULL,
    note                VARCHAR(200) NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'WAITING',
    decision_note       VARCHAR(200) NULL,
    decided_by_name     VARCHAR(120) NULL,
    decided_at          TIMESTAMP    NULL,
    created_by_user_id  BIGINT       NOT NULL,
    created_by_name     VARCHAR(120) NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_move_requests_public_id UNIQUE (public_id),
    CONSTRAINT chk_move_requests_direction CHECK (direction IN ('IN', 'OUT')),
    CONSTRAINT chk_move_requests_day_part CHECK (day_part IN ('MORNING', 'AFTERNOON', 'EVENING')),
    CONSTRAINT chk_move_requests_status CHECK (status IN ('WAITING', 'APPROVED', 'REFUSED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Moving in or out with a vehicle, approved by the Society Admin';

CREATE INDEX idx_move_requests_day ON move_requests (move_on, status);
CREATE INDEX idx_move_requests_creator ON move_requests (created_by_user_id, created_at);

CREATE TABLE amenities (
    amenity_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    name                VARCHAR(80)  NOT NULL,
    details             VARCHAR(300) NULL,
    open_hour           TINYINT UNSIGNED NOT NULL,
    close_hour          TINYINT UNSIGNED NOT NULL,
    slot_hours          TINYINT UNSIGNED NOT NULL,
    price               INT UNSIGNED NOT NULL DEFAULT 0,
    days_ahead          SMALLINT UNSIGNED NOT NULL DEFAULT 30,
    is_active           TINYINT(1)   NOT NULL DEFAULT 1,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_amenities_public_id UNIQUE (public_id),
    CONSTRAINT chk_amenities_hours CHECK (open_hour < close_hour AND close_hour <= 24
        AND slot_hours BETWEEN 1 AND 24 AND open_hour + slot_hours <= close_hour)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Things residents can book: hall, gym, court';

CREATE TABLE amenity_bookings (
    booking_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    amenity_id          BIGINT UNSIGNED NOT NULL,
    booked_on           DATE         NOT NULL,
    start_hour          TINYINT UNSIGNED NOT NULL,
    end_hour            TINYINT UNSIGNED NOT NULL,
    price               INT UNSIGNED NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'BOOKED',
    created_by_user_id  BIGINT       NOT NULL,
    created_by_name     VARCHAR(120) NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    taken               TINYINT GENERATED ALWAYS AS (IF(status = 'BOOKED', 1, NULL)) STORED,

    CONSTRAINT uq_amenity_bookings_public_id UNIQUE (public_id),
    CONSTRAINT uq_amenity_bookings_slot UNIQUE (amenity_id, booked_on, start_hour, taken),
    CONSTRAINT fk_amenity_bookings_amenity FOREIGN KEY (amenity_id) REFERENCES amenities (amenity_id),
    CONSTRAINT chk_amenity_bookings_status CHECK (status IN ('BOOKED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One slot of an amenity for one flat';

CREATE INDEX idx_amenity_bookings_unit ON amenity_bookings (unit_public_id, booked_on);
