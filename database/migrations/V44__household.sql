-- V44__household.sql
-- JanNet Society: who lives in a flat and what each person may do.
--
--   CO_OWNER      a second owner. Only the owner can invite one, and the Society
--                 Admin confirms. Same rights in the flat as the owner.
--   family_of     whose family a FAMILY member is: the owners' or the tenant's.
--   lives_here    FALSE on an owner = the flat is rented out: while it has an
--                 approved tenant, the gate asks the tenant's side and the
--                 owners' side does not see the visitors.
--   home_since    a person sees visitors of the flat only from this moment, so
--                 nobody sees the visitors of the people who lived there before.
--   stay_until    last day of the rent agreement; access ends after it.
--   may_...       what the owner (or the tenant, for their own family) allows.
--                 Owners and co-owners may always do everything.
--
-- An invitation (V43) can now also be for a flat: co-owner, tenant or family.

ALTER TABLE society_memberships
    DROP CHECK chk_society_memberships_role,
    DROP CHECK chk_society_memberships_unit;

ALTER TABLE society_memberships
    ADD COLUMN family_of       VARCHAR(10) NULL AFTER unit_label,
    ADD COLUMN lives_here      BOOLEAN     NOT NULL DEFAULT TRUE AFTER family_of,
    ADD COLUMN home_since      TIMESTAMP   NULL AFTER lives_here,
    ADD COLUMN stay_until      DATE        NULL AFTER home_since,
    ADD COLUMN may_admit       BOOLEAN     NOT NULL DEFAULT TRUE AFTER stay_until,
    ADD COLUMN may_make_codes  BOOLEAN     NOT NULL DEFAULT TRUE AFTER may_admit,
    ADD COLUMN may_manage_help BOOLEAN     NOT NULL DEFAULT TRUE AFTER may_make_codes,
    ADD COLUMN may_pay         BOOLEAN     NOT NULL DEFAULT TRUE AFTER may_manage_help,
    ADD CONSTRAINT chk_society_memberships_role CHECK (role IN
        ('SOCIETY_ADMIN', 'MAINTENANCE', 'WORKER', 'GUARD', 'OWNER', 'CO_OWNER', 'TENANT', 'FAMILY')),
    ADD CONSTRAINT chk_society_memberships_unit CHECK (
        (role IN ('OWNER', 'CO_OWNER', 'TENANT', 'FAMILY') AND unit_public_id IS NOT NULL)
        OR (role IN ('SOCIETY_ADMIN', 'MAINTENANCE', 'WORKER', 'GUARD') AND unit_public_id IS NULL)),
    ADD CONSTRAINT chk_society_memberships_family_of CHECK (
        family_of IS NULL OR (role = 'FAMILY' AND family_of IN ('OWNER', 'TENANT'))),
    ADD CONSTRAINT chk_society_memberships_stay CHECK (stay_until IS NULL OR role = 'TENANT');

-- Family members so far: the owners' family. Paying bills is off for family until allowed.
UPDATE society_memberships SET family_of = 'OWNER', may_pay = FALSE WHERE role = 'FAMILY';

-- For the job that ends stays.
CREATE INDEX idx_society_memberships_stay ON society_memberships (stay_until);

ALTER TABLE society_invitations
    DROP CHECK chk_society_invitations_role;

ALTER TABLE society_invitations
    ADD COLUMN unit_public_id CHAR(36)    NULL AFTER role,
    ADD COLUMN unit_label     VARCHAR(40) NULL AFTER unit_public_id,
    ADD COLUMN family_of      VARCHAR(10) NULL AFTER unit_label,
    ADD COLUMN stay_until     DATE        NULL AFTER family_of,
    ADD CONSTRAINT chk_society_invitations_role CHECK (
        (role IN ('MAINTENANCE', 'WORKER', 'GUARD') AND unit_public_id IS NULL)
        OR (role IN ('CO_OWNER', 'TENANT', 'FAMILY') AND unit_public_id IS NOT NULL));

-- Flats that already have a tenant count as rented out: the gate asks the tenant.
UPDATE society_memberships o
    JOIN society_memberships t ON t.society_id = o.society_id AND t.unit_public_id = o.unit_public_id
        AND t.role = 'TENANT' AND t.status = 'APPROVED'
    SET o.lives_here = FALSE
    WHERE o.role = 'OWNER';
