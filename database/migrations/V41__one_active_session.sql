-- V41__one_active_session.sql
-- One account works on one device at a time.
--
-- active_session_id is the refresh-token family (refresh_tokens.family_id) of
-- the device that is signed in now. A new sign-in replaces it, and access
-- tokens carry the same id, so the earlier device stops at its next request
-- instead of working until its access token runs out.
-- NULL = nobody is signed in, or the last sign-in was before this change (the
-- first device that refreshes its session then becomes the active one).

ALTER TABLE users
    ADD COLUMN active_session_id CHAR(36) NULL
    COMMENT 'refresh_tokens.family_id of the one device signed in now';
