# JanNet Society: pilot launch checklist (Section 7)

For the first 5 to 6 societies on the Oracle server. Tick every line; a "no"
in "Go / no-go" means wait.

## A. Before the first society (team)

- [ ] Sections 2 to 7 merged to `main`; CI green (Backend, AI Service, Flutter, Docker, CodeQL, Trivy, Secret scan).
- [ ] Release tag made; arm64 and amd64 images published.
- [ ] Oracle server running the tag (`jannet-oracle.sh status`: backend UP, certificate valid for more than 30 days).
- [ ] Data moved from AWS and checked (log in, old complaints and photos open).
- [ ] Worker points at Oracle; https://jannet-ai.pages.dev works on a phone (Android and iPhone) and a laptop.
- [ ] Nightly backup timer on; one backup opened with `open-backup` and loaded on a laptop MySQL as a test.
- [ ] `BACKUP_PASSPHRASE` and the Super Admin password in the team's password manager (not in chats).
- [ ] Production start shows no `SOCIETY_*` warnings (`sudo docker logs jannet-backend | grep -i society`).
- [ ] `SocietyIsolationTest` and `SocietyWorkforceMysqlTest` ran (not skipped) on a laptop against the release.
- [ ] Brevo e-mail works (registration OTP arrives); push is off unless Firebase is set up.
- [ ] AWS pilot kept for 7 days as the fallback, then stopped.

## B. For each society

- [ ] Super Admin creates the society (name, address, PIN code, **location**: it becomes the default boundary).
- [ ] Society Admin named and logged in; mobile number checked.
- [ ] Blocks and flats generated or pasted; flat count matches the society's list.
- [ ] Society Admin sets the boundary from the middle of the society (Workers now > Set the society boundary).
- [ ] Guards, maintenance team and workers added by mobile number; workers' trades set.
- [ ] Residents told how to join (find society by name or PIN, pick flat, wait for approval); owners approve tenants and family.
- [ ] Guard phone: guard logged in, gate desk opens, a test visitor, a test code and a test daily help in/out done.
- [ ] One helpdesk complaint filed, assigned, fixed and closed end to end.
- [ ] One notice posted by the Society Admin and received by a resident.
- [ ] 30-minute training for the Society Admin and each guard shift (gate desk, call the flat after 2 minutes, codes, block list, SOS, staff and daily help).

## C. First two weeks (daily, 10 minutes)

- [ ] `jannet-oracle.sh status`: backend UP, disk below 70 %, last backup from last night.
- [ ] Backend log errors: `sudo docker logs --since 24h jannet-backend 2>&1 | grep -c ERROR`.
- [ ] Society Admins' feedback collected (WhatsApp or call), problems written as GitHub issues.
- [ ] "To review" on each board checked by its Society Admin.
- [ ] Oracle inbox checked for idle or capacity notices.

## D. Go / no-go for more societies

- [ ] No data seen across societies; no open security issue.
- [ ] Backups restored successfully at least once.
- [ ] Guards use the gate desk for most visitors (not paper).
- [ ] Server memory and CPU leave room (`free -h`, `uptime`).
