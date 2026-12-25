-- V42__resident_proof.sql
-- JanNet Society: a resident adds a proof (rent agreement or electricity bill)
-- to a join request; the Society Admin looks at it before approving.
--
-- proof_key is the storage key of the photo. It is set only while the request
-- waits: the file is deleted and the key cleared as soon as the request is
-- decided or withdrawn. proof_type stays, so the society can later see which
-- kind of proof was checked. Identity documents such as Aadhaar are never asked for.

ALTER TABLE society_memberships
    ADD COLUMN proof_type         VARCHAR(20)  NULL AFTER unit_label,
    ADD COLUMN proof_key          VARCHAR(255) NULL AFTER proof_type,
    ADD COLUMN proof_added_at     TIMESTAMP    NULL AFTER proof_key,
    ADD COLUMN proof_requested_at TIMESTAMP    NULL AFTER proof_added_at,
    ADD CONSTRAINT chk_society_memberships_proof CHECK (
        proof_type IS NULL OR proof_type IN ('RENT_AGREEMENT', 'ELECTRICITY_BILL')),
    ADD CONSTRAINT chk_society_memberships_proof_key CHECK (proof_key IS NULL OR proof_type IS NOT NULL);

-- For the clean-up of files whose request is already decided.
CREATE INDEX idx_society_memberships_proof ON society_memberships (proof_key);
