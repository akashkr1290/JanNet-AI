-- V6__board_events.sql  (society database, NOT the platform database)
-- JanNet Society: events on the community board, with "I will come".
--
-- Two more settings live in society_settings (V4), no new table is needed:
--   community.approve_every_post  1 = posts and polls of members wait for the
--                                 Society Admin; missing or 0 = shown at once
--   community.resident_polls      0 = only the Society Admin starts polls;
--                                 missing or 1 = every member can

ALTER TABLE community_posts
    DROP CHECK chk_community_posts_kind,
    ADD COLUMN event_at    TIMESTAMP    NULL AFTER poll_closes_at,
    ADD COLUMN event_place VARCHAR(120) NULL AFTER event_at,
    ADD CONSTRAINT chk_community_posts_kind CHECK (kind IN ('POST', 'POLL', 'NOTICE', 'EVENT')),
    ADD CONSTRAINT chk_community_posts_event CHECK ((kind = 'EVENT') = (event_at IS NOT NULL)),
    ADD CONSTRAINT chk_community_posts_place CHECK (event_place IS NULL OR kind = 'EVENT');

CREATE INDEX idx_community_posts_kind ON community_posts (kind, status, created_at);

CREATE TABLE community_event_guests (
    post_id             BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (post_id, user_id),
    CONSTRAINT fk_community_event_guests_post FOREIGN KEY (post_id) REFERENCES community_posts (post_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Members who said they come to an event; only the number is shown';
