-- V12__society_money.sql  (society database, NOT the platform database)
-- JanNet Society: extra charges, part payments, other income, budget, booking
-- money and salaries. All amounts are whole rupees, all dates Indian dates.
--
-- bills.title: NULL = the maintenance bill of the month (one per flat);
-- otherwise an extra charge with its own name (one per flat, month and name).
-- bills.paid_part: confirmed part payments; the bill stays DUE until the rest
-- is paid.
--
-- amenity_bookings: paid_on = price and deposit arrived. The price is income of
-- the society at once, the deposit is not. settled_on = the deposit (or, for a
-- cancelled booking, price and deposit) was given back; kept = what the society
-- kept of it.
--
-- staff_salaries: what was worked out and paid. The ledger shows one sum for
-- all salaries (society_expenses), never a name.

ALTER TABLE bills DROP INDEX uq_bills_active;
ALTER TABLE bills DROP COLUMN active_key;
ALTER TABLE bills
    ADD COLUMN title VARCHAR(60) NULL AFTER period,
    ADD COLUMN paid_part INT NOT NULL DEFAULT 0 AFTER amount,
    ADD COLUMN active_key VARCHAR(80) GENERATED ALWAYS AS
        (IF(status = 'CANCELLED', NULL, CONCAT(period, ':', unit_public_id,
            IF(title IS NULL, '', CONCAT(':', MD5(LOWER(title))))))) STORED,
    ADD CONSTRAINT uq_bills_active UNIQUE (active_key),
    ADD CONSTRAINT chk_bills_paid_part CHECK (paid_part >= 0 AND paid_part < amount);
CREATE INDEX idx_bills_open ON bills (status, due_on);

ALTER TABLE bill_payments ADD COLUMN is_part BOOLEAN NOT NULL DEFAULT FALSE AFTER penalty;

ALTER TABLE society_expenses
    ADD COLUMN category VARCHAR(16) NOT NULL DEFAULT 'OTHER' AFTER title,
    ADD COLUMN source VARCHAR(8) NOT NULL DEFAULT 'MANUAL' AFTER category,
    ADD CONSTRAINT chk_society_expenses_category CHECK (category IN ('SALARY', 'SECURITY', 'ELECTRICITY', 'WATER',
        'LIFT', 'REPAIR', 'CLEANING', 'GARDEN', 'EVENT', 'OFFICE', 'OTHER')),
    ADD CONSTRAINT chk_society_expenses_source CHECK (source IN ('MANUAL', 'SALARY', 'BOOKING'));

CREATE TABLE society_income (
    income_id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    title               VARCHAR(80)  NOT NULL,
    amount              INT          NOT NULL,
    received_on         DATE         NOT NULL,
    source              VARCHAR(8)   NOT NULL DEFAULT 'MANUAL',
    added_by_user_id    BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    removed_at          TIMESTAMP    NULL,
    remove_reason       VARCHAR(200) NULL,

    CONSTRAINT uq_society_income_public_id UNIQUE (public_id),
    CONSTRAINT chk_society_income_amount CHECK (amount BETWEEN 1 AND 100000000),
    CONSTRAINT chk_society_income_source CHECK (source IN ('MANUAL', 'BOOKING')),
    CONSTRAINT chk_society_income_removed CHECK (removed_at IS NULL OR remove_reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Money of the society that is not from bills; shown to its residents in the ledger';
CREATE INDEX idx_society_income_received ON society_income (received_on);

CREATE TABLE society_budget (
    year_start          SMALLINT     NOT NULL,
    category            VARCHAR(16)  NOT NULL,
    amount              INT          NOT NULL,
    updated_by_user_id  BIGINT       NOT NULL,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (year_start, category),
    CONSTRAINT chk_society_budget_amount CHECK (amount BETWEEN 1 AND 1000000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Planned spending of a financial year (April of year_start to March)';

ALTER TABLE amenity_bookings
    ADD COLUMN paid_on DATE NULL,
    ADD COLUMN paid_method VARCHAR(8) NULL,
    ADD COLUMN income_public_id CHAR(36) NULL,
    ADD COLUMN settled_on DATE NULL,
    ADD COLUMN kept INT UNSIGNED NOT NULL DEFAULT 0;

CREATE TABLE staff_pay (
    user_id             BIGINT       NOT NULL PRIMARY KEY,
    monthly_pay         INT          NOT NULL,
    base_days           TINYINT      NOT NULL,
    updated_by_user_id  BIGINT       NOT NULL,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT chk_staff_pay CHECK (monthly_pay BETWEEN 1 AND 1000000 AND base_days BETWEEN 1 AND 31)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Agreed pay of a month and the working days it is for';

CREATE TABLE staff_salaries (
    salary_id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    period              CHAR(7)      NOT NULL,
    user_id             BIGINT       NOT NULL,
    person_name         VARCHAR(120) NOT NULL,
    days                TINYINT      NOT NULL,
    base_days           TINYINT      NOT NULL,
    monthly_pay         INT          NOT NULL,
    amount              INT          NOT NULL,
    paid_on             DATE         NOT NULL,
    expense_public_id   CHAR(36)     NOT NULL,
    created_by_user_id  BIGINT       NOT NULL,

    CONSTRAINT uq_staff_salaries UNIQUE (period, user_id),
    CONSTRAINT chk_staff_salaries CHECK (days BETWEEN 1 AND 31 AND amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Salary of one person for one month; one expense holds the sum of all';
CREATE INDEX idx_staff_salaries_expense ON staff_salaries (expense_public_id);
