-- V11__facilities.sql  (society database, NOT the platform database)
-- JanNet Society: facilities with rules, and the removal of a Society Admin.
--
-- amenities.bookable = 0: open to everybody, only shown with hours and rules
-- (gym, play area). places: how many flats can have the same time (guest parking).
-- month_limit: bookings of one flat in a month. no_dues: a flat with a late
-- bill cannot book. deposit and price are paid to the society, not here.
--
-- amenity_bookings.status: WAITING (needs_approval) -> BOOKED | REFUSED,
-- BOOKED or WAITING -> CANCELLED. "taken" is the place while waiting or booked,
-- so the unique key still stops two flats from having the same place.
--
-- admin_removals: one Society Admin asked to remove another; a second one, not
-- the person, has to say yes within 7 days.

ALTER TABLE amenities
    ADD COLUMN kind VARCHAR(16) NOT NULL DEFAULT 'OTHER' AFTER name,
    ADD COLUMN bookable TINYINT(1) NOT NULL DEFAULT 1 AFTER details,
    ADD COLUMN places TINYINT UNSIGNED NOT NULL DEFAULT 1 AFTER slot_hours,
    ADD COLUMN max_people SMALLINT UNSIGNED NULL AFTER places,
    ADD COLUMN deposit INT UNSIGNED NOT NULL DEFAULT 0 AFTER price,
    ADD COLUMN needs_approval TINYINT(1) NOT NULL DEFAULT 0 AFTER days_ahead,
    ADD COLUMN month_limit TINYINT UNSIGNED NULL AFTER needs_approval,
    ADD COLUMN no_dues TINYINT(1) NOT NULL DEFAULT 0 AFTER month_limit,
    ADD COLUMN photo_key VARCHAR(255) NULL AFTER no_dues,
    ADD CONSTRAINT chk_amenities_places CHECK (places BETWEEN 1 AND 50);

UPDATE amenities SET kind = CASE
    WHEN LOWER(name) LIKE '%hall%' OR LOWER(name) LIKE '%club%' THEN 'HALL'
    WHEN LOWER(name) LIKE '%gym%' THEN 'GYM'
    WHEN LOWER(name) LIKE '%pool%' THEN 'POOL'
    WHEN LOWER(name) LIKE '%court%' THEN 'COURT'
    WHEN LOWER(name) LIKE '%lawn%' OR LOWER(name) LIKE '%garden%' THEN 'LAWN'
    WHEN LOWER(name) LIKE '%parking%' THEN 'GUEST_PARKING'
    ELSE 'OTHER' END;

CREATE INDEX idx_amenity_bookings_day ON amenity_bookings (amenity_id, booked_on);

ALTER TABLE amenity_bookings DROP INDEX uq_amenity_bookings_slot;
ALTER TABLE amenity_bookings DROP CHECK chk_amenity_bookings_status;
ALTER TABLE amenity_bookings DROP COLUMN taken;
ALTER TABLE amenity_bookings
    ADD COLUMN place_no TINYINT UNSIGNED NOT NULL DEFAULT 1 AFTER end_hour,
    ADD COLUMN deposit INT UNSIGNED NOT NULL DEFAULT 0 AFTER price,
    ADD COLUMN guests SMALLINT UNSIGNED NULL AFTER deposit,
    ADD COLUMN note VARCHAR(200) NULL AFTER guests,
    ADD COLUMN decision_note VARCHAR(200) NULL AFTER status,
    ADD COLUMN decided_by_name VARCHAR(120) NULL AFTER decision_note,
    ADD COLUMN taken TINYINT UNSIGNED GENERATED ALWAYS AS
        (IF(status IN ('WAITING', 'BOOKED'), place_no, NULL)) STORED,
    ADD CONSTRAINT chk_amenity_bookings_status CHECK (status IN ('WAITING', 'BOOKED', 'REFUSED', 'CANCELLED')),
    ADD CONSTRAINT uq_amenity_bookings_slot UNIQUE (amenity_id, booked_on, start_hour, taken);

CREATE TABLE amenity_closures (
    closure_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    amenity_id          BIGINT UNSIGNED NOT NULL,
    from_day            DATE         NOT NULL,
    to_day              DATE         NOT NULL,
    reason              VARCHAR(120) NOT NULL,
    created_by_user_id  BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_amenity_closures_public_id UNIQUE (public_id),
    CONSTRAINT fk_amenity_closures_amenity FOREIGN KEY (amenity_id) REFERENCES amenities (amenity_id),
    CONSTRAINT chk_amenity_closures_days CHECK (from_day <= to_day)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Days a facility is closed, for example for cleaning';

CREATE TABLE admin_removals (
    membership_public_id CHAR(36)    NOT NULL PRIMARY KEY,
    asked_by_user_id    BIGINT       NOT NULL,
    asked_by_name       VARCHAR(120) NOT NULL,
    asked_at            TIMESTAMP    NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='A Society Admin another admin wants to remove; a second admin decides';
