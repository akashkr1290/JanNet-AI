-- V8__ratings_and_gate_passes.sql  (society database, NOT the platform database)
-- JanNet Society: residents rate their daily help, and give them a gate pass
-- for things they take out.
--
-- helper_ratings: one rating per resident and helper; a new one replaces it.
-- Residents see the average, never who gave which stars.
--
-- gate_passes: "she may take out: 2 bags of old clothes". Valid on one Indian
-- calendar day. The guard sees open passes at the gate; marking the helper out
-- uses them up. Status:  OPEN -> USED (guard) | CANCELLED (resident)

CREATE TABLE helper_ratings (
    helper_id     BIGINT UNSIGNED  NOT NULL,
    user_id       BIGINT           NOT NULL,
    stars         TINYINT UNSIGNED NOT NULL,
    updated_at    TIMESTAMP        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (helper_id, user_id),
    CONSTRAINT fk_helper_ratings_helper FOREIGN KEY (helper_id) REFERENCES daily_helpers (helper_id) ON DELETE CASCADE,
    CONSTRAINT chk_helper_ratings_stars CHECK (stars BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Stars a resident gives a daily help';

CREATE TABLE gate_passes (
    pass_id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    helper_id           BIGINT UNSIGNED NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    unit_label          VARCHAR(40)  NOT NULL,
    items               VARCHAR(200) NOT NULL,
    valid_on            DATE         NOT NULL,
    status              VARCHAR(10)  NOT NULL DEFAULT 'OPEN',
    created_by_user_id  BIGINT       NOT NULL,
    created_by_name     VARCHAR(120) NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    used_at             TIMESTAMP    NULL,
    used_by_name        VARCHAR(120) NULL,

    CONSTRAINT uq_gate_passes_public_id UNIQUE (public_id),
    CONSTRAINT fk_gate_passes_helper FOREIGN KEY (helper_id) REFERENCES daily_helpers (helper_id) ON DELETE CASCADE,
    CONSTRAINT chk_gate_passes_status CHECK (status IN ('OPEN', 'USED', 'CANCELLED')),
    CONSTRAINT chk_gate_passes_used CHECK ((status = 'USED') = (used_at IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Things a daily help may take out of the society on one day';

CREATE INDEX idx_gate_passes_helper ON gate_passes (helper_id, status, valid_on);
CREATE INDEX idx_gate_passes_unit ON gate_passes (unit_public_id, valid_on);
