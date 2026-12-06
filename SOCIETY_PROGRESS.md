# JanNet Society: progress

Design: "JanNet Society: system design" (team design document).
Say "CONTINUE" to resume from the first unchecked item.

## Sections

| # | Section | Status |
| --- | --- | --- |
| 1 | Foundation: per-society database and user, society router, society token, isolation tests | Done (merged to main 3a7d6d0) |
| 2 | Society onboarding: blocks/units generator and CSV, join request and approval, Public/Society picker | Done (merged to main, PR #29) |
| 3 | Helpdesk complaints: AI category, maintenance queue, worker assignment, close/reopen, time limits (Figma UI) | Done (merged to main, PR #29) |
| 4 | Gate and visitors: visitor approval, phone-call fallback, visitor codes, resident vehicles and plate reading, block list, SOS, daily PDF, push, 90-day clean-up (Figma UI) | Done (merged to main, PR #29) |
| 5 | Workers and community: duty and attendance, live map inside the society boundary, daily help with gate code, community board with an abuse/spam check (Figma UI) | Patches ready, applied together with Sections 6 and 7 |
| 6 | Oracle Cloud hosting: arm64 images, server script, second MySQL for societies, encrypted backups, move from AWS, deploy workflow | Patches ready, applied together with Sections 5 and 7 |
| 7 | Security hardening and pilot launch: audit log, per-person limits, production checks, secret scan, security guide, launch checklist | Patches ready, applied together with Sections 5 and 6 |

## Section 1 commits

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: add societies and society memberships (V39) | Shivangi | [x] | [x] |
| 02 | db: add the first society database schema (blocks, units) | Shivangi | [x] | [x] |
| 03 | backend: add society settings, database naming and per-society credentials | Akash | [x] | [x] |
| 04 | backend: provision a database and MySQL user for each society | Akash | [x] | [x] |
| 05 | backend: add society and membership entities for the platform database | Akash | [x] | [x] |
| 06 | backend: route society queries to the society's own database | Akash | [x] | [x] |
| 07 | backend: society entry token and per-request society context | Akash | [x] | [x] |
| 08 | backend: Super Admin creates a society with its own database | Akash | [x] | [x] |
| 09 | test: society isolation release gate and access rules | Akash | [x] | [x] |
| 10 | docs: society foundation guide and progress file | Akash | [x] | [x] |

## Section 2 commits

Apply order: Shivangi, then Akash, then Sonu (one patch file each).

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: index societies for search by name and PIN code (V40) | Shivangi | [x] | [x] |
| 02 | db: demo society unit lists for onboarding tests | Shivangi | [x] | [x] |
| 03 | backend: find a society and request to join a flat | Akash | [x] | [x] |
| 04 | backend: Society Admin adds blocks and flats (one, generator, CSV) | Akash | [x] | [x] |
| 05 | backend: approve or reject society join requests | Akash | [x] | [x] |
| 06 | backend: Society Admin adds staff by mobile number | Akash | [x] | [x] |
| 07 | docs: society onboarding guide, Postman requests and progress | Akash | [x] | [x] |
| 08 | flutter: society API client and session | Sonu | [x] | [x] |
| 09 | flutter: find a society and ask to join a flat | Sonu | [x] | [x] |
| 10 | flutter: Society Admin adds blocks and flats | Sonu | [x] | [x] |
| 11 | flutter: join requests, members and staff | Sonu | [x] | [x] |
| 12 | flutter: Super Admin creates societies and names a Society Admin | Sonu | [x] | [x] |
| 13 | flutter: Public or Society picker and the society home | Sonu | [x] | [x] |
| 14 | flutter: society onboarding text in six Indian languages | Sonu | [x] | [x] |

## Section 3 commits

Applied together with Section 2. Apply order: Shivangi, Nandini, Akash, Sonu
(one patch file each, Section 2 and 3 commits combined).

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: helpdesk tables in every society database (society V2) | Shivangi | [x] | [x] |
| 02 | ai: helpdesk category for society complaints | Nandini | [x] | [x] |
| 03 | backend: ai-service client for society complaint categories | Akash | [x] | [x] |
| 04 | backend: residents file helpdesk complaints with photos | Akash | [x] | [x] |
| 05 | backend: maintenance team queue, category and worker assignment | Akash | [x] | [x] |
| 06 | backend: workers start jobs and mark them fixed with an after photo | Akash | [x] | [x] |
| 07 | backend: residents close, rate or reopen a fixed complaint | Akash | [x] | [x] |
| 08 | backend: helpdesk time limits and automatic closing | Akash | [x] | [x] |
| 09 | backend: in-app notifications for helpdesk complaints | Akash | [x] | [x] |
| 10 | test: helpdesk SQL against a real society database | Akash | [x] | [x] |
| 11 | backend: my memberships include the flat id | Akash | [x] | [x] |
| 12 | docs: society helpdesk guide, Postman requests and progress | Akash | [x] | [x] |
| 13 | flutter: helpdesk API client and models | Sonu | [x] | [x] |
| 14 | flutter: residents file and follow helpdesk complaints | Sonu | [x] | [x] |
| 15 | flutter: maintenance queue, category picker and worker assignment | Sonu | [x] | [x] |
| 16 | flutter: workers see their jobs and mark them fixed | Sonu | [x] | [x] |
| 17 | flutter: helpdesk text in six Indian languages | Sonu | [x] | [x] |

## Section 4 commits

Applied together with Sections 2 and 3. Apply order: Shivangi, Nandini, Akash,
Sonu (one patch file each, Section 2, 3 and 4 commits combined).

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: gate tables in every society database (society V3) | Shivangi | [x] | [x] |
| 02 | ai: read vehicle number plates for the society gate | Nandini | [x] | [x] |
| 03 | backend: ai-service client for number plates | Akash | [x] | [x] |
| 04 | backend: phone push for urgent society alerts | Akash | [x] | [x] |
| 05 | backend: guard logs visitors and the flat approves or denies | Akash | [x] | [x] |
| 06 | backend: residents pre-approve guests with one-time codes | Akash | [x] | [x] |
| 07 | backend: residents' own vehicles and number plates at the gate | Akash | [x] | [x] |
| 08 | backend: Society Admin block list at the gate | Akash | [x] | [x] |
| 09 | backend: SOS button alerts guards and the Society Admin | Akash | [x] | [x] |
| 10 | backend: daily gate register PDF | Akash | [x] | [x] |
| 11 | backend: gate clean-up: unanswered visitors, ended codes and 90-day deletion | Akash | [x] | [x] |
| 12 | test: gate SQL against a real society database | Akash | [x] | [x] |
| 13 | docs: society gate guide, Postman requests and progress | Akash | [x] | [x] |
| 14 | flutter: gate API client and models | Sonu | [x] | [x] |
| 15 | flutter: guard desk: log visitors, call the flat, codes and vehicles | Sonu | [x] | [x] |
| 16 | flutter: residents let visitors in, pre-approve guests and list vehicles | Sonu | [x] | [x] |
| 17 | flutter: SOS button and gate block list | Sonu | [x] | [x] |
| 18 | flutter: gate text in six Indian languages | Sonu | [x] | [x] |

## Sections 5, 6 and 7 commits

Applied together. Apply order: Shivangi, Nandini, Akash, Sonu (one patch file each).

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: society workers, daily help and community tables (V4) | Shivangi | [ ] | [ ] |
| 02 | db: society audit log table (V5) | Shivangi | [ ] | [ ] |
| 03 | ai: community post check for abuse, threats, spam and ID numbers | Nandini | [ ] | [ ] |
| 04 | backend: ask ai-service to check community posts | Akash | [ ] | [ ] |
| 05 | backend: society audit log and per-person limits | Akash | [ ] | [ ] |
| 06 | backend: worker duty, gate attendance and the live map | Akash | [ ] | [ ] |
| 07 | backend: daily help with a gate code and monthly attendance | Akash | [ ] | [ ] |
| 08 | backend: community board with notices, posts, polls and comments | Akash | [ ] | [ ] |
| 09 | backend: housekeeping for duty, daily help, locations and the audit log | Akash | [ ] | [ ] |
| 10 | test: Section 5 and audit SQL against a real society database | Akash | [ ] | [ ] |
| 11 | backend: limit SOS and visitor codes per person, audit the block list | Akash | [ ] | [ ] |
| 12 | backend: production checks for society database settings | Akash | [ ] | [ ] |
| 13 | ci: build backend and ai-service images for arm64 too | Akash | [ ] | [ ] |
| 14 | deploy: Oracle Cloud server script and a separate MySQL for societies | Akash | [ ] | [ ] |
| 15 | deploy: move the pilot's data from AWS to Oracle | Akash | [ ] | [ ] |
| 16 | ci: deploy release tags to the Oracle server | Akash | [ ] | [ ] |
| 17 | docs: Oracle Cloud Always Free guide | Akash | [ ] | [ ] |
| 18 | ci: scan pull requests for secrets | Akash | [ ] | [ ] |
| 19 | docs: society security guide and pilot launch checklist | Akash | [ ] | [ ] |
| 20 | docs: workers and community guide, Postman requests and progress | Akash | [ ] | [ ] |
| 21 | flutter: worker duty and the live map of workers | Sonu | [ ] | [ ] |
| 22 | flutter: guard marks staff and daily help in and out | Sonu | [ ] | [ ] |
| 23 | flutter: residents add daily help and see their monthly attendance | Sonu | [ ] | [ ] |
| 24 | flutter: community board with notices, polls and comments | Sonu | [ ] | [ ] |
| 25 | flutter: Society Admin audit log screen | Sonu | [ ] | [ ] |
| 26 | flutter: Duty and Community tabs and Section 5 steps on Home | Sonu | [ ] | [ ] |
| 27 | flutter: workers and community text in six Indian languages | Sonu | [ ] | [ ] |
| 28 | test: workforce and community models, boundary drawing and poll card | Sonu | [ ] | [ ] |

## Decisions in force (team may change)

- One server; one database and one MySQL user per society.
- Platform database = the existing `jannet_ai` database (accounts already live there).
- Society features use plain JDBC (`SocietyJdbc`), not JPA.
- Pending Sahayak insights patch must be renumbered to V41 before it is applied (V39 and V40 are taken).
- The app remembers the last Public/Society choice per device; logout forgets it.
- UI: Figma file "JanNet Society - App screens" (team "jennet ai", Starter plan: about 20 Figma tool calls a month); Flutter follows it with the JanNet tokens.
- Helpdesk: home photos are not sent to Gemini unless SOCIETY_SEND_PHOTOS_TO_GEMINI=true; photos only (no video) in Section 3.
- Helpdesk: fixed complaints close automatically after 3 days; a complaint can be reopened at most 3 times.
- Helpdesk notifications are in-app only.
- Gate: visitor alerts and SOS are in-app plus push (Firebase, when configured on the server). The app does not register Firebase devices yet; it checks for waiting visitors every few seconds while open, and the guard phones the flat after 2 minutes.
- Gate: no ID card scans; one optional visitor photo; register rows, photos, used codes and resolved SOS alerts are deleted after 90 days; residents never see a visitor's mobile number.
- Gate: plate photos are read by Tesseract OCR and never stored; Gemini reads plates only if SOCIETY_PLATE_GEMINI_FALLBACK=true.
- Gate: offline guard phone (store and sync later) is not built yet.
- Workers: location is kept only on duty and inside the society boundary, once a minute, deleted when duty ends or after 24 hours; shared only while the Duty screen is open (no background service).
- Daily help: one record per mobile number shared by flats, one fixed 6-digit gate code; residents see only their own flats.
- Community: member posts and comments are checked by ai-service (rules; Gemini only if SOCIETY_MODERATION_USE_GEMINI=true); flagged ones wait for the Society Admin; if the check is down, posts are shown.
- Hosting: Oracle Cloud Always Free (Ampere A1, 4 OCPU, 24 GB), never upgraded to Pay As You Go; web app stays on Cloudflare Pages; society databases on a second MySQL server.
- Security: Society Admin actions and gate actions on staff and daily help go to the society audit log; attendance and audit kept 400 days.

## Next

Apply Sections 5, 6 and 7 together; merge after backend tests, ai-service
tests, `flutter analyze` and `flutter test` pass on the laptops and in CI.
Then tag a release and move the pilot to Oracle (docs/ORACLE_CLOUD.md) and
launch with docs/SOCIETY_LAUNCH_CHECKLIST.md. Guides: docs/SOCIETY_ONBOARDING.md,
docs/SOCIETY_HELPDESK.md, docs/SOCIETY_GATE.md, docs/SOCIETY_WORKERS_COMMUNITY.md,
docs/SOCIETY_SECURITY.md.
