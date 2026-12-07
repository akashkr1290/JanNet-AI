-- V5__audit.sql  (society database, NOT the platform database)
-- JanNet Society, Section 7 (Security hardening).
--
-- An append-only record of sensitive actions inside one society: Society Admin
-- decisions (block list, community moderation, society boundary), guard actions
-- on staff and daily help, and removal of people. The Society Admin can read it
-- in the app. Rows older than the retention period (400 days by default,
-- app.society.audit.retention-days) are deleted by the audit sweep.
--
-- The backend only ever INSERTs into this table during normal work, and the
-- sweep DELETEs old rows. Nothing UPDATEs it.

CREATE TABLE society_audit_log (
    audit_id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    actor_user_id       BIGINT       NOT NULL,
    actor_name          VARCHAR(120) NOT NULL,
    actor_role          VARCHAR(16)  NOT NULL,
    action              VARCHAR(40)  NOT NULL,
    target_type         VARCHAR(24)  NOT NULL,
    target_id           VARCHAR(36)  NULL,
    detail              VARCHAR(300) NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Who did what and when inside this society, newest first in the app';

CREATE INDEX idx_society_audit_time ON society_audit_log (created_at);
CREATE INDEX idx_society_audit_actor ON society_audit_log (actor_user_id, created_at);
CREATE INDEX idx_society_audit_target ON society_audit_log (target_type, target_id);
