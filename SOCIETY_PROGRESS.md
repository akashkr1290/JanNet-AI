# JanNet Society: progress

Design: "JanNet Society: system design" (team design document).
Say "CONTINUE" to resume from the first unchecked item.

## Sections

| # | Section | Status |
| --- | --- | --- |
| 1 | Foundation: per-society database and user, society router, society token, isolation tests | Done (merged to main 3a7d6d0) |
| 2 | Society onboarding: blocks/units generator and CSV, join request and approval, Public/Society picker | Patches ready (14 commits), applied together with Sections 3 and 4 |
| 3 | Helpdesk complaints: AI category, maintenance queue, worker assignment, close/reopen, time limits (Figma UI) | Patches ready (17 commits), applied together with Sections 2 and 4 |
| 4 | Gate and visitors: visitor approval, phone-call fallback, visitor codes, resident vehicles and plate reading, block list, SOS, daily PDF, push, 90-day clean-up (Figma UI) | Patches ready (18 commits), applied together with Sections 2 and 3 |
| 5 | Workers and community | Not started |
| 6 | Oracle Cloud hosting | Not started |
| 7 | Security hardening and pilot launch | Not started |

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
| 01 | db: index societies for search by name and PIN code (V40) | Shivangi | [ ] | [ ] |
| 02 | db: demo society unit lists for onboarding tests | Shivangi | [ ] | [ ] |
| 03 | backend: find a society and request to join a flat | Akash | [ ] | [ ] |
| 04 | backend: Society Admin adds blocks and flats (one, generator, CSV) | Akash | [ ] | [ ] |
| 05 | backend: approve or reject society join requests | Akash | [ ] | [ ] |
| 06 | backend: Society Admin adds staff by mobile number | Akash | [ ] | [ ] |
| 07 | docs: society onboarding guide, Postman requests and progress | Akash | [ ] | [ ] |
| 08 | flutter: society API client and session | Sonu | [ ] | [ ] |
| 09 | flutter: find a society and ask to join a flat | Sonu | [ ] | [ ] |
| 10 | flutter: Society Admin adds blocks and flats | Sonu | [ ] | [ ] |
| 11 | flutter: join requests, members and staff | Sonu | [ ] | [ ] |
| 12 | flutter: Super Admin creates societies and names a Society Admin | Sonu | [ ] | [ ] |
| 13 | flutter: Public or Society picker and the society home | Sonu | [ ] | [ ] |
| 14 | flutter: society onboarding text in six Indian languages | Sonu | [ ] | [ ] |

## Section 3 commits

Applied together with Section 2. Apply order: Shivangi, Nandini, Akash, Sonu
(one patch file each, Section 2 and 3 commits combined).

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: helpdesk tables in every society database (society V2) | Shivangi | [ ] | [ ] |
| 02 | ai: helpdesk category for society complaints | Nandini | [ ] | [ ] |
| 03 | backend: ai-service client for society complaint categories | Akash | [ ] | [ ] |
| 04 | backend: residents file helpdesk complaints with photos | Akash | [ ] | [ ] |
| 05 | backend: maintenance team queue, category and worker assignment | Akash | [ ] | [ ] |
| 06 | backend: workers start jobs and mark them fixed with an after photo | Akash | [ ] | [ ] |
| 07 | backend: residents close, rate or reopen a fixed complaint | Akash | [ ] | [ ] |
| 08 | backend: helpdesk time limits and automatic closing | Akash | [ ] | [ ] |
| 09 | backend: in-app notifications for helpdesk complaints | Akash | [ ] | [ ] |
| 10 | test: helpdesk SQL against a real society database | Akash | [ ] | [ ] |
| 11 | backend: my memberships include the flat id | Akash | [ ] | [ ] |
| 12 | docs: society helpdesk guide, Postman requests and progress | Akash | [ ] | [ ] |
| 13 | flutter: helpdesk API client and models | Sonu | [ ] | [ ] |
| 14 | flutter: residents file and follow helpdesk complaints | Sonu | [ ] | [ ] |
| 15 | flutter: maintenance queue, category picker and worker assignment | Sonu | [ ] | [ ] |
| 16 | flutter: workers see their jobs and mark them fixed | Sonu | [ ] | [ ] |
| 17 | flutter: helpdesk text in six Indian languages | Sonu | [ ] | [ ] |

## Section 4 commits

Applied together with Sections 2 and 3. Apply order: Shivangi, Nandini, Akash,
Sonu (one patch file each, Section 2, 3 and 4 commits combined).

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: gate tables in every society database (society V3) | Shivangi | [ ] | [ ] |
| 02 | ai: read vehicle number plates for the society gate | Nandini | [ ] | [ ] |
| 03 | backend: ai-service client for number plates | Akash | [ ] | [ ] |
| 04 | backend: phone push for urgent society alerts | Akash | [ ] | [ ] |
| 05 | backend: guard logs visitors and the flat approves or denies | Akash | [ ] | [ ] |
| 06 | backend: residents pre-approve guests with one-time codes | Akash | [ ] | [ ] |
| 07 | backend: residents' own vehicles and number plates at the gate | Akash | [ ] | [ ] |
| 08 | backend: Society Admin block list at the gate | Akash | [ ] | [ ] |
| 09 | backend: SOS button alerts guards and the Society Admin | Akash | [ ] | [ ] |
| 10 | backend: daily gate register PDF | Akash | [ ] | [ ] |
| 11 | backend: gate clean-up: unanswered visitors, ended codes and 90-day deletion | Akash | [ ] | [ ] |
| 12 | test: gate SQL against a real society database | Akash | [ ] | [ ] |
| 13 | docs: society gate guide, Postman requests and progress | Akash | [ ] | [ ] |
| 14 | flutter: gate API client and models | Sonu | [ ] | [ ] |
| 15 | flutter: guard desk: log visitors, call the flat, codes and vehicles | Sonu | [ ] | [ ] |
| 16 | flutter: residents let visitors in, pre-approve guests and list vehicles | Sonu | [ ] | [ ] |
| 17 | flutter: SOS button and gate block list | Sonu | [ ] | [ ] |
| 18 | flutter: gate text in six Indian languages | Sonu | [ ] | [ ] |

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
- Gate: offline guard phone (store and sync later) and daily help attendance are not in Section 4 (daily help comes with workers in Section 5).

## Next

Apply Sections 2, 3 and 4 together; merge after backend tests, ai-service
tests, `flutter analyze` and `flutter test` pass on the laptops and in CI.
Then Section 5 (workers and community). Guides: docs/SOCIETY_ONBOARDING.md,
docs/SOCIETY_HELPDESK.md, docs/SOCIETY_GATE.md.
