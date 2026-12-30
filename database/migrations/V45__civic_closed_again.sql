-- V45__civic_closed_again.sql
-- The Civic side shows "Coming soon" again for everybody. The switch "Civic is
-- open for everyone" goes back to off; an administrator can turn it on in
-- Setup, Civic side. The passcode stays. Accounts that entered it before enter
-- it again: from now on it opens Civic for 12 hours (CivicAccessService).

DELETE FROM settings WHERE scope = 'PLATFORM' AND `key` = 'civic_open';
DELETE FROM settings WHERE scope = 'USER' AND `key` = 'civic_unlocked_with';
