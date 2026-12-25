-- V7__billing.sql  (society database, NOT the platform database)
-- JanNet Society: maintenance bills, payments, expenses.
--
-- Money never passes through JanNet: residents pay the society's own UPI ID
-- (or cash, cheque, bank transfer) and the Society Admin confirms that the
-- money arrived. All amounts are whole rupees. All dates are Indian dates.
--
-- Bill status:     DRAFT (only the Society Admin sees it) -> DUE -> CHECK (the
--                  resident sent a UTR number) -> PAID;  CHECK -> DUE when the
--                  payment is refused;  DUE -> CANCELLED (wrong bill)
-- "Late" is not a status: it is DUE after due_on.
-- Payment status:  PENDING -> CONFIRMED | REFUSED;  CONFIRMED -> REFUSED when
--                  the Society Admin confirmed by mistake
--
-- The penalty is worked out from the rule copied into the bill when it was
-- sent, so a later change of the settings never changes an old bill. The
-- amount is fixed the moment a payment is entered.

CREATE TABLE billing_settings (
    settings_id         TINYINT      NOT NULL PRIMARY KEY DEFAULT 1,
    auto_create         BOOLEAN      NOT NULL DEFAULT FALSE,
    create_day          TINYINT      NOT NULL DEFAULT 1,
    pay_by_day          TINYINT      NOT NULL DEFAULT 10,
    unit_amount         INT          NOT NULL DEFAULT 0,
    penalty_kind        VARCHAR(8)   NOT NULL DEFAULT 'NONE',
    penalty_amount      INT          NOT NULL DEFAULT 0,
    penalty_percent     DECIMAL(4,2) NOT NULL DEFAULT 0,
    grace_days          TINYINT      NOT NULL DEFAULT 5,
    upi_id              VARCHAR(130) NULL,
    last_auto_period    CHAR(7)      NULL,
    updated_by_user_id  BIGINT       NULL,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT chk_billing_settings_one_row CHECK (settings_id = 1),
    CONSTRAINT chk_billing_settings_days CHECK (create_day BETWEEN 1 AND 28 AND pay_by_day BETWEEN 1 AND 28),
    CONSTRAINT chk_billing_settings_amount CHECK (unit_amount BETWEEN 0 AND 1000000),
    CONSTRAINT chk_billing_settings_penalty CHECK (penalty_kind IN ('NONE', 'FIXED', 'PERCENT')),
    CONSTRAINT chk_billing_settings_penalty_value CHECK (penalty_amount >= 0 AND penalty_percent BETWEEN 0 AND 5),
    CONSTRAINT chk_billing_settings_grace CHECK (grace_days BETWEEN 0 AND 60)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One row: how maintenance bills are made and paid in this society';

INSERT INTO billing_settings (settings_id) VALUES (1);

CREATE TABLE billing_unit_amounts (
    unit_public_id      CHAR(36)     NOT NULL PRIMARY KEY,
    amount              INT          NOT NULL,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT chk_billing_unit_amounts CHECK (amount BETWEEN 0 AND 1000000)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Units that pay another monthly amount than the usual one; 0 = no bill';

CREATE TABLE bills (
    bill_id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    period              CHAR(7)      NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    amount              INT          NOT NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'DRAFT',
    due_on              DATE         NULL,
    penalty_kind        VARCHAR(8)   NOT NULL DEFAULT 'NONE',
    penalty_amount      INT          NOT NULL DEFAULT 0,
    penalty_percent     DECIMAL(4,2) NOT NULL DEFAULT 0,
    grace_days          TINYINT      NOT NULL DEFAULT 0,
    penalty_removed_why VARCHAR(200) NULL,
    cancel_reason       VARCHAR(200) NULL,
    reminded_at         TIMESTAMP    NULL,
    sent_at             TIMESTAMP    NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    -- one bill per unit and month; a cancelled bill does not count
    active_key          VARCHAR(44)  GENERATED ALWAYS AS
                        (IF(status = 'CANCELLED', NULL, CONCAT(period, ':', unit_public_id))) STORED,

    CONSTRAINT uq_bills_public_id UNIQUE (public_id),
    CONSTRAINT uq_bills_active UNIQUE (active_key),
    CONSTRAINT chk_bills_period CHECK (REGEXP_LIKE(period, '^20[0-9]{2}-(0[1-9]|1[0-2])$')),
    CONSTRAINT chk_bills_amount CHECK (amount BETWEEN 1 AND 1000000),
    CONSTRAINT chk_bills_status CHECK (status IN ('DRAFT', 'DUE', 'CHECK', 'PAID', 'CANCELLED')),
    CONSTRAINT chk_bills_due CHECK (status = 'DRAFT' OR due_on IS NOT NULL),
    CONSTRAINT chk_bills_penalty CHECK (penalty_kind IN ('NONE', 'FIXED', 'PERCENT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One maintenance bill per unit and month';

CREATE INDEX idx_bills_period ON bills (period, status);
CREATE INDEX idx_bills_unit ON bills (unit_public_id, period);

CREATE TABLE bill_payments (
    payment_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    bill_id             BIGINT UNSIGNED NOT NULL,
    amount              INT          NOT NULL,
    penalty             INT          NOT NULL DEFAULT 0,
    method              VARCHAR(8)   NOT NULL,
    reference           VARCHAR(40)  NULL,
    paid_on             DATE         NOT NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'PENDING',
    entered_by_user_id  BIGINT       NOT NULL,
    entered_at          TIMESTAMP    NOT NULL,
    decided_by_user_id  BIGINT       NULL,
    decided_at          TIMESTAMP    NULL,
    refuse_reason       VARCHAR(200) NULL,
    -- the same UTR number cannot pay two bills
    active_utr          VARCHAR(40)  GENERATED ALWAYS AS
                        (IF(status <> 'REFUSED' AND method = 'UPI', reference, NULL)) STORED,

    CONSTRAINT uq_bill_payments_public_id UNIQUE (public_id),
    CONSTRAINT uq_bill_payments_utr UNIQUE (active_utr),
    CONSTRAINT fk_bill_payments_bill FOREIGN KEY (bill_id) REFERENCES bills (bill_id) ON DELETE RESTRICT,
    CONSTRAINT chk_bill_payments_amount CHECK (amount > 0 AND penalty >= 0 AND penalty < amount),
    CONSTRAINT chk_bill_payments_method CHECK (method IN ('UPI', 'CASH', 'CHEQUE', 'BANK')),
    CONSTRAINT chk_bill_payments_utr CHECK (method <> 'UPI' OR REGEXP_LIKE(reference, '^[0-9]{12}$')),
    CONSTRAINT chk_bill_payments_status CHECK (status IN ('PENDING', 'CONFIRMED', 'REFUSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Payments of bills; amount includes the penalty. payment_id is the receipt number';

CREATE INDEX idx_bill_payments_bill ON bill_payments (bill_id, status);
CREATE INDEX idx_bill_payments_paid ON bill_payments (status, paid_on);

CREATE TABLE society_expenses (
    expense_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    title               VARCHAR(80)  NOT NULL,
    amount              INT          NOT NULL,
    spent_on            DATE         NOT NULL,
    photo_key           VARCHAR(300) NULL,
    added_by_user_id    BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    removed_at          TIMESTAMP    NULL,
    remove_reason       VARCHAR(200) NULL,

    CONSTRAINT uq_society_expenses_public_id UNIQUE (public_id),
    CONSTRAINT chk_society_expenses_amount CHECK (amount BETWEEN 1 AND 100000000),
    CONSTRAINT chk_society_expenses_removed CHECK (removed_at IS NULL OR remove_reason IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='What the society spent; shown to its residents in the ledger';

CREATE INDEX idx_society_expenses_spent ON society_expenses (spent_on);
