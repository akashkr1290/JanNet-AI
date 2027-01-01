-- V46__treasurer_and_committee.sql
-- MyNivjan Society: two more roles of the admin team. They belong to the society, not to a flat; a person who
-- lives there keeps the membership of the flat as well.
--
--   TREASURER   bills, payments, expenses, budget and booking money
--   COMMITTEE   reads the ledger, budget, reports, machines and committee papers, and can say yes to a big
--               expense; changes nothing

ALTER TABLE society_memberships
    DROP CHECK chk_society_memberships_role,
    DROP CHECK chk_society_memberships_unit;

ALTER TABLE society_memberships
    ADD CONSTRAINT chk_society_memberships_role CHECK (role IN
        ('SOCIETY_ADMIN', 'TREASURER', 'COMMITTEE', 'MAINTENANCE', 'WORKER', 'GUARD',
         'OWNER', 'CO_OWNER', 'TENANT', 'FAMILY')),
    ADD CONSTRAINT chk_society_memberships_unit CHECK (
        (role IN ('OWNER', 'CO_OWNER', 'TENANT', 'FAMILY') AND unit_public_id IS NOT NULL)
        OR (role IN ('SOCIETY_ADMIN', 'TREASURER', 'COMMITTEE', 'MAINTENANCE', 'WORKER', 'GUARD')
            AND unit_public_id IS NULL));
