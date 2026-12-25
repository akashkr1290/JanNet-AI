-- V43__society_staff_invitations.sql
-- JanNet Society: the Society Admin invites a guard, worker or maintenance
-- person with a link. A link works once, for one mobile number, for 48 hours.
--
-- Only the SHA-256 hash of the code in the link is stored, so the table cannot
-- be used to open an invitation. Rows are deleted 30 days after they end
-- (InvitationSweepJob), because they hold the mobile number of a person who
-- may never have joined.

CREATE TABLE society_invitations (
    invitation_id   BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id       CHAR(36)        NOT NULL,
    society_id      BIGINT UNSIGNED NOT NULL,
    role            VARCHAR(20)     NOT NULL,
    mobile_number   VARCHAR(15)     NOT NULL,
    code_hash       CHAR(64)        NOT NULL,
    invited_by      BIGINT UNSIGNED NULL,
    expires_at      TIMESTAMP       NOT NULL,
    accepted_at     TIMESTAMP       NULL,
    accepted_by     BIGINT UNSIGNED NULL,
    cancelled_at    TIMESTAMP       NULL,
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_society_invitations_public_id UNIQUE (public_id),
    CONSTRAINT uq_society_invitations_code UNIQUE (code_hash),
    CONSTRAINT fk_society_invitations_society
        FOREIGN KEY (society_id) REFERENCES societies (society_id)
        ON DELETE CASCADE,
    CONSTRAINT fk_society_invitations_invited_by
        FOREIGN KEY (invited_by) REFERENCES users (user_id)
        ON DELETE SET NULL,
    CONSTRAINT fk_society_invitations_accepted_by
        FOREIGN KEY (accepted_by) REFERENCES users (user_id)
        ON DELETE SET NULL,
    CONSTRAINT chk_society_invitations_role CHECK (role IN ('MAINTENANCE', 'WORKER', 'GUARD')),
    CONSTRAINT chk_society_invitations_end CHECK (accepted_at IS NULL OR cancelled_at IS NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='JanNet Society: one-time links that let a person join a society as staff';

CREATE INDEX idx_society_invitations_society ON society_invitations (society_id, expires_at);
CREATE INDEX idx_society_invitations_expires ON society_invitations (expires_at);
