-- V40__society_search_index.sql
-- JanNet Society, Section 2 (onboarding).
--
-- Residents find their society by name, city or PIN code before sending a
-- join request (GET /api/v1/societies/search). Only ACTIVE societies are
-- listed, so the search filters on status first.

CREATE INDEX idx_societies_status_name ON societies (status, name);
CREATE INDEX idx_societies_status_pincode ON societies (status, pincode);
