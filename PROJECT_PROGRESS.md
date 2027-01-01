CURRENT PHASE: Phase 23 — Final Integration Testing (FINAL PHASE — COMPLETE)
CURRENT MODULE: all — final integration verification (ARCHITECTURE.md
Section 8's Phase -> Component map: "23 | all — final integration
testing"). This phase touched application source in exactly one place,
for a genuine defect this phase's own real-execution validation found
(see COMPLETED and DECISIONS THIS PHASE below):
database/migrations/V6__create_complaints.sql had one CHECK constraint
removed because MySQL 8 rejects it outright. Every other line of
backend/ai-service/flutter/docker/.github source is byte-for-byte
unchanged from the Phase 22 baseline — confirmed by a full `diff -rq`
against the untouched `jannet-ai-phase22.zip` extraction, captured
verbatim in PHASE_HANDOFF.md's "Diff audit against Phase 22."
CURRENT TASK: Complete — none in progress. THIS IS THE FINAL PHASE. There
is no Phase 24.


---

PHASE 23 SCOPE DETERMINATION (done before any file was touched):

Read PHASE_HANDOFF.md, this file (Phase 22 body), PROJECT_INTEGRATION.md,
and ARCHITECTURE.md in full first, per this project's own established
convention since Phase 1. ARCHITECTURE.md Section 8 names this phase's
component plainly: `23 | all — final integration testing`. PHASE_HANDOFF.md's
own "Next phase" note (from Phase 22) told this phase to check, as its
very first real action, whether Phase 22's Terraform had been applied and
whether the inherited V1-V18 Flyway migrations had finally run against a
real MySQL instance — that became this phase's first and highest-priority
action once tooling availability was confirmed (see below), not an
afterthought.

Confirmed before writing anything:
- `jannet-ai-phase22.zip` was extracted and inspected in full (top-level
  structure, all four living docs read completely) before any edit.
- This sandbox's toolchain was re-checked from scratch rather than assumed
  from any prior phase's note (tool availability has changed phase-to-phase
  throughout this project's history — Phase 20 found pypi.org reachable
  for the first time, Phase 22 found no AWS reach at all): `java` (21,
  pre-installed), `python3` (3.12, pre-installed), `mvn` (installable via
  `apt-get install maven` — a first for this project), `mysql-server`
  (installable via `apt-get install mysql-server`, real MySQL 8.0.46 — a
  first for this project), `docker`/`dockerd` (installable as a package
  but a running daemon was not attempted — out of scope to chase for a
  verification-only phase once real MySQL execution, the project's single
  highest-priority gap, was confirmed reachable instead), `terraform`
  (still not installable — HashiCorp's registry/release domains are not
  on this workspace's network allow-list), `flutter`/`dart` SDK (still not
  installable — no reachable distribution channel on the allow-list).
  Maven Central (`repo.maven.apache.org`) itself remains unreachable even
  with `mvn` installed — confirmed by a real `mvn compile` attempt that
  failed exactly as expected (cannot resolve `spring-boot-starter-parent`
  in offline mode) — so a full backend compile/test run remains NOT
  VERIFIED, same as every phase since Phase 3, not a regression introduced
  this phase.
- Because real MySQL 8 finally became reachable for the first time in this
  project's history, running the full, real Flyway migration set against
  it was treated as this phase's single highest-priority validation
  action, exactly as Phase 22's own handoff note anticipated — not a nice-
  to-have alongside everything else.
- `JanNet_AI_SRS_BRD_FRS.docx` was re-scanned via `python-docx` (666
  paragraphs; full heading/section map extracted) to confirm the 21-point
  verification checklist supplied with this phase's instructions maps onto
  real, already-built SRS modules and screens rather than inventing new
  ones to check against — it does, one-to-one (Sections 13/14/17/18/19/20
  cover exactly the 21 checklist items).
- No new feature work was in scope. Phase 23's job is verification and
  the fix of genuine integration defects that verification surfaces, per
  this phase's own explicit instructions ("do not invent missing
  features," "fix only issues required for final project completion").

COMPLETED:

**Real execution, for the first time in this project's history:**
- Installed MySQL 8.0.46 (matching `docker-compose.yml`'s pinned
  `mysql:8.0` image and `rds.tf`'s Phase 22 Terraform version) and ran
  every one of the 18 Flyway migrations (`V1__create_wards.sql` through
  `V18__widen_status_history_actor_type.sql`) against it, in order, via
  the real `mysql` CLI. **Found a genuine defect on the very first real
  run**: `V6__create_complaints.sql` failed with MySQL error 3823 —
  InnoDB refuses to allow a column that carries a foreign key's
  referential action (`fk_complaints_parent_complaint ... ON DELETE SET
  NULL`, a self-referencing FK on `parent_complaint_id`) to also
  participate in a CHECK constraint (`chk_complaints_not_self_parent`).
  This is a real MySQL/InnoDB platform limitation that no amount of
  static review (brace/paren balance, manual SQL reading — this
  project's only prior validation method for this file, across 22
  phases) could have caught, because it only manifests against a real
  server. **Fixed** by removing the CHECK constraint and documenting why
  directly in the migration file — confirmed safe because the identical
  rule is already enforced at the application layer
  (`ComplaintService`'s DUPLICATE-decision branch explicitly rejects
  `parentComplaintId.equals(complaintId)` with an
  `InvalidStateTransitionException` before any row is written), so the
  CHECK was pure defense-in-depth, not the only guard against a
  self-referencing complaint. **Re-ran all 18 migrations clean** after
  the fix: zero errors, all 15 expected tables created
  (`wards`, `departments`, `users`, `locations`, `complaints`, `images`,
  `predictions`, `budget`, `status_history`, `notifications`,
  `audit_logs`, `settings`, `routing_rules`, `otp_verifications`,
  `refresh_tokens`). This closes this project's single longest-standing
  carried-forward gap, flagged unchanged in every phase's living docs
  since Phase 3.
- Re-ran `database/validation/validate_migrations.py` (Phase 20) against
  the fixed migration set: passes clean (18 migrations, 15 entities, no
  version-sequence/FK-ordering/SQL-syntax problems, no entity/schema
  column-name drift).
- Installed the ai-service's non-heavyweight real dependencies
  (`fastapi`, `pydantic`, `pydantic-settings`, `httpx`,
  `python-multipart`, `numpy`, `Pillow`, `opencv-python-headless`,
  `pytest`, `pytest-asyncio`, `pytest-cov`) from `pypi.org` and ran the
  **real** pytest suite: **74/74 tests passing**, matching Phase 20's own
  first real run exactly — confirms the ai-service test suite still
  passes, for real, at the Phase 22 baseline. `ultralytics`,
  `google-generativeai`, and `pytesseract` remain unnecessary for a real
  test run because `yolo_service.py`/`gemini_service.py`/`ocr_service.py`
  import them lazily/optionally at runtime (Phase 7/9/10's own documented
  design), not at module load — confirmed by the successful `import
  app.main` this test run required.
- `python3 -m py_compile` against every `.py` file under `ai-service/`:
  zero syntax errors — a real compile-level check, not the balance-check
  substitute used for backend Java/Flutter Dart (see below).
- `bash -n` against every shell script in the project (`database/scripts/
  backup.sh`\|`restore.sh`, `deployment/scripts/deploy.sh`\|`rollback.sh`\|
  `health-check.sh`, `deployment/flutter/build_release.sh`) plus
  `deployment/scripts/ec2-user-data.sh.tpl` with its Terraform
  `${...}` interpolations mechanically stripped first: zero syntax
  errors, same result as every phase since these scripts were written.
- `yaml.safe_load` against all six `.github/workflows/*.yml` files,
  `.github/dependabot.yml`, and `docker/docker-compose.yml`: all parse
  clean. `deployment/docker-compose.prod-override.yml` needed a
  Compose-spec-aware loader (its `build: !reset null` / `depends_on:
  !reset` lines use the real Docker Compose merge-spec `!reset` tag,
  which plain YAML doesn't recognize) — confirmed structurally correct
  with a custom PyYAML constructor for that tag; this is the same
  category of parser-quirk-not-a-defect Phase 21 already documented for
  the `on:` boolean key. Both Postman JSON files
  (`postman/JanNet_AI.postman_collection.json`,
  `postman/JanNet_AI_Local.postman_environment.json`) parse clean via
  `json.load`.

**Manual/static validation (this project's established method for
components no real compiler/SDK exists for in this sandbox):**
- Brace/paren balance check (comments and string literals stripped) on
  all 195 backend Java files (`src/main/java` + `src/test/java`): zero
  imbalances.
- Brace/paren/bracket balance check (comments and string literals
  stripped, including triple-quote-style handling) on all 55 Flutter Dart
  files (`lib/` + `test/`): zero imbalances.
- Brace balance check on all 10 Terraform `.tf` files under
  `deployment/aws/terraform/`: zero imbalances.
- Full endpoint cross-check: extracted every `@GetMapping`/
  `@PostMapping`/`@PutMapping`/`@PatchMapping` from all 11 backend
  controllers (51 endpoints) plus all 5 `ai-service` routes (4 `/api/v1/
  ai/*` + `/health`) and compared one-for-one against
  `postman/JanNet_AI.postman_collection.json`'s 56 requests: **exact
  match, 56 = 56**, reconfirming Phase 19's original one-for-one claim
  still holds unchanged at the Phase 22 baseline.
  **Superseded (audit GAP-044, fix Phase 06):** by the Sep 2026 forensic
  audit the collection had drifted (18 backend endpoints missing, so this
  "56 = 56" no longer held). The collection now has 109 requests (fix Phase 07) in 18
  folders: every backend controller mapping (96 incl. the Phase 06-07
  additions) is present, checked by an automated mapping-vs-collection
  diff, plus the ai-service internal routes. See postman/README.md.
- Reviewed `SecurityConfig.java`'s full `authorizeHttpRequests` chain:
  every business path group (`/auth/**` permitAll; `/users/me/**`,
  `/wards/**`, `/complaints/**`, `/departments/**`, `/admin/**`,
  `/notifications/**` authenticated()) is either explicitly listed or
  falls through to the `anyRequest().authenticated()` fail-closed
  default (`/dashboard/**` has no explicit rule and relies on that
  default, which is itself the file's own documented design — not a gap).
  No endpoint is reachable unauthenticated outside the documented
  `/auth/**`/`/actuator/health`/`/actuator/info`/`/swagger-ui/**`
  allow-list.
- Confirmed all eight Flutter `*_api.dart` client files
  (`auth_api.dart`, `user_api.dart`, `complaints_api.dart`,
  `department_api.dart`, `dashboard_api.dart`, `notification_api.dart`,
  `admin_api.dart`, `settings_api.dart`) exist and correspond to a real
  backend controller module; ward lookup is called from `auth_api.dart`
  (registration flow), not a separate client, matching Phase 17's own
  documented Ward-at-registration design.

**Genuine integration issues found and fixed this phase:**
1. `database/migrations/V6__create_complaints.sql` — the MySQL 8
   CHECK-constraint-vs-self-referencing-FK defect described in detail
   above. The only application-source change this phase made.
2. `deployment/{aws` — a stray, empty, malformed directory left over
   from Phase 22's own packaging (a shell brace-expansion command that
   ran without expanding, most likely `mkdir -p
   deployment/{aws,terraform,scripts,nginx,ssm}` executed under `sh`
   rather than `bash`, or with the brace pattern quoted) — confirmed
   empty (zero files) via a recursive `find` before deletion, so nothing
   was lost by removing it. Deleted.

**NOT VERIFIED (honestly documented, not silently assumed complete):**
- A full backend `mvn clean verify`/compile — Maven itself is now
  installable in this sandbox (a first), but Maven Central
  (`repo.maven.apache.org`) is not on the network allow-list, confirmed
  by a real attempted `mvn compile` failing exactly as expected on the
  unresolvable `spring-boot-starter-parent` parent POM. Unchanged since
  Phase 3 — not a regression, a persistent environment constraint.
- Flutter `pub get`/`analyze`/`test`/`build` — no Flutter/Dart SDK
  distribution channel reachable from this sandbox's allow-list.
  Unchanged since this project's first Flutter phase (6).
- `terraform validate`/`plan`/`apply` — no HashiCorp registry/release
  domain reachable. Unchanged since Phase 22.
- A real Docker build/`docker compose up` — `docker.io` is installable
  via `apt`, but standing up and validating a working Docker daemon
  inside this sandbox (nested-containerization concerns) was not
  attempted this phase; real MySQL execution was correctly prioritized
  instead as this project's actual single highest-priority gap per
  Phase 22's own handoff note. Unchanged since Phase 18/21.
- Live AWS Terraform apply, live GitHub Actions execution, live Postman/
  Newman run against a running server, a real signed Flutter release
  build — all unchanged from Phase 22/21/19/21 respectively; none of the
  infrastructure those require exists in or is reachable from this
  sandbox.
- The Postman collection was cross-checked structurally (JSON validity,
  one-for-one endpoint-count/path match against live controller source)
  but was not executed against a running server with Newman — no live
  server was stood up this phase (would have required the still-
  unreachable Maven Central to build the backend). Unchanged since
  Phase 19.

DECISIONS THIS PHASE:
- Documented in full in `PROJECT_INTEGRATION.md` Section 6 (new Phase 23
  entries): the `chk_complaints_not_self_parent` removal and why it's
  safe, the stray-directory deletion, and the final verification-scope
  boundary (fix only genuine defects verification surfaces; no new
  features).
- Did not attempt to stand up a Docker daemon or chase a live AWS/
  Terraform/GitHub-Actions run — real MySQL execution was the correct,
  higher-priority use of this phase's one genuinely new tooling
  capability (an installable `mysql-server` package), per Phase 22's own
  explicit handoff instruction to treat that as "the priority validation
  moment it's been waiting for across 22 phases."
- Did not rework the removed CHECK constraint into a `BEFORE INSERT/
  UPDATE` trigger as an alternative fix — the application-layer guard
  already covers the same rule with a clearer error message
  (`InvalidStateTransitionException` with a human-readable reason) than a
  raw trigger `SIGNAL` would, and this project's own established
  principle (see ARCHITECTURE.md's Key learnings) is that a DB constraint
  duplicating an application-layer guard can be safely removed once
  that's documented — exactly this case.

FINAL PROJECT STATUS: All 21 verification checkpoints from this phase's
own instructions are covered (see PHASE_HANDOFF.md's Phase 23 entry for
the itemized pass/NOT-VERIFIED breakdown per checkpoint). Diff audit
against Phase 22 confirms exactly two changes: the one-file migration fix
and the one stray-directory deletion — zero unintended modifications,
zero deletions of real project content. `jannet-ai-phase23.zip` is the
final project deliverable. **There is no Phase 24.**

---

## Post-Phase-23 maintenance: complete Flutter UI redesign

Patch: `jannet-ai-complete-ui-redesign.patch` (Flutter + docs only; no backend, database, AI-service or API change).

- **Design system.** New tokens and theme (`lib/core/theme/`) and shared components (`lib/core/widgets/jan_*.dart`). See `docs/UI_DESIGN_SYSTEM.md`.
- **Screens restyled.** Every existing screen now uses the reference visual language (`UI Photo.zip`):
  - auth (login, register, OTP, MFA, forgot and reset password)
  - the citizen shell and its screens
  - notifications, settings and privacy/terms
  - officer, verification, department head and admin shells and screens
- **Logic and API calls are unchanged.**
  - Registration and OTP still use the real `/auth` endpoints, with no hard-coded or simulated OTP.
  - Image capture, preview, remove and replace are still wired to `image_picker` and multipart upload.
- **Deliberately not added.**
  - No onboarding or standalone profile screen, because neither existed. The web auth brand panel carries the onboarding messages, and Settings shows a profile header from `GET /users/me`.
  - No notification read/unread state (the backend has no such field).
  - No community map (the endpoint returns ward aggregates only).
- **Verification.** No Flutter SDK was available in the working sandbox.
  - `flutter analyze`, `flutter test` and `flutter build web`/`apk` were **NOT EXECUTED**.
  - Static checks that were executed:
    - tree-sitter Dart parse of every changed file
    - a named/required-parameter check against the Flutter 3.47.1 framework source
    - a member-name check and an import resolution check
    - `tool/check_accessibility.py`, with 0 violations
  - New widget tests are in `test/core/widgets/jan_components_test.dart`. They were written, but NOT EXECUTED.

---

## Post-UI-redesign gap fix

Patch: `jannet-ai-post-ui-gap-fix.patch`. Flutter and docs only; no backend, database or AI-service change. Full classification and rationale: `docs/POST_UI_GAP_FIX.md`.

- **Fixed:**
  - **Complaint and after-photo uploads.** They were sent as `application/octet-stream` and so rejected by `ComplaintService.validatePhoto`. Photos now go as bytes with their real content type.
  - **Web photo flow.** It is real now: browser file chooser, mobile-browser camera, preview, remove and replace, all without `dart:io`.
  - **Ward/Area at registration (SRS 16.1).** Loaded from the existing public `GET /api/v1/public/wards` endpoint.
  - **My Profile (SRS 15.1 profile management and reputation score).** Uses the existing `GET` and `PUT /users/me`.
  - **First-launch onboarding.** Taken from the approved design reference; client-only.
- **Documented, not built:**
  - A geographic community map (class E: no map package, provider or ward geometry).
  - Notification read/unread state (class D: no SRS 20.5 contract or schema support).
  - Photos on complaint list cards (class D: the list DTO deliberately omits images).
  - OTP login (class D: no requirement, no endpoint).
- **Verification:** static checks only.
  - `flutter analyze`, `flutter test` and the builds were NOT EXECUTED (no SDK).
  - New tests: `test/core/api/upload_file_test.dart` and `test/features/onboarding/onboarding_screen_test.dart`.

---

## Photo relevance check before submit (Dec 2026)

Patch: `akash-photo-relevance.patch` (one patch, applied by Akash). Problem: any photo was accepted, so selfies, rooms and screenshots became complaints, stored photos and AI jobs, loading the server, the database and the Verification Team.

- **What changed.** A complaint photo must show a public civic problem BEFORE anything is stored.
  - **ai-service:** new `POST /api/v1/ai/relevance` (`relevance_service.py`, `gemini_service.check_relevance`). A YOLOv11 detection is always accepted. Otherwise Gemini decides. A civic problem outside the six categories (fallen tree, broken footpath, blocked drain ...) is accepted as GENERAL.
  - **backend:** `PhotoRelevanceGate` runs after `ImageQualityGate` on `POST /complaints`. A photo that shows no civic problem gets 422 `PHOTO_NOT_RELEVANT`, and no complaint, photo or AI job is created. New `POST /complaints/photo-check` runs the same checks without storing anything. Answers are cached by photo SHA-256 (15 min), so the app's check and the submit share one AI call.
  - **Flutter:** the photo is checked as soon as it is added ("Checking that the photo shows the problem..."). A refused photo is not taken and the reason is shown at the photo step. A refusal on submit is also shown there.
- **Team decisions (20 Dec 2026).**
  - Gemini or ai-service unavailable → the photo is ACCEPTED (old behaviour, AI pipeline and Verification Team review it).
  - A civic problem outside the six categories → accepted as GENERAL.
  - Public complaints only. JanNet Society helpdesk photos are not sent to Gemini (privacy, unchanged).
- **Config.** `PHOTO_RELEVANCE_GATE_ENABLED` (default true), `PHOTO_RELEVANCE_CACHE_MINUTES` (default 15). Gemini uses the existing `GEMINI_API_KEY` / `GEMINI_MODEL_NAME`. Each new photo costs one more Gemini call on the free tier; a quota error falls back to accepting.
- **Postman.** "Check Photo Before Submit" (folder 4) and "Relevance Check (intake)" (folder 12).
- **Verification.**
  - ai-service: `pytest` EXECUTED. 342 passed, including the 23 new tests in `tests/test_relevance.py`. 6 failed only because the `v1.1` weights were a Git LFS pointer in the sandbox (same 6 fail without this change).
  - backend: Maven Central was not reachable from the sandbox, so `mvn test` was NOT EXECUTED there. Java syntax of every changed file was checked. New tests: `PhotoRelevanceGateTest`, `AiServiceClientRelevanceTest`, 5 new cases in `ComplaintControllerTest`.
  - Flutter: no SDK in the sandbox, so `flutter analyze` / `flutter test` were NOT EXECUTED there. New test: `test/features/complaints/photo_check_test.dart`.

---

## Pilot release v0.9.1-pilot (21 Dec 2026)

- **Photo relevance check live.** PR #36 (`v0.9.0-pilot`) plus PR #38. On the pilot server a synthetic text image was refused by `/api/v1/ai/relevance` with `decided_by: GEMINI` ("a screenshot or text graphic, not a civic issue").
- **CPU-only PyTorch (PR #38).** The `v0.9.0-pilot` ai-service image did not fit on the server (pull failed with "no space left on device" on `nvidia/cu13`), because PyPI torch 2.16 bundles NVIDIA CUDA libraries. `docker/Dockerfile.ai-service` now installs torch and torchvision from the CPU index first, and the build fails if torch is a CUDA build or a `site-packages/nvidia` folder exists. Result: arm64 image build 21 min instead of 39 min; server disk 82% → 55% after the deploy; `torch 2.16.0+cpu`, `cuda: None`.
- **Deploy script.** `jannet-oracle.sh deploy` re-runs itself with sudo (the config folder is root-only, so the config check failed as the ubuntu user).
- **Server access.** No Elastic IP and SSH allowed from one home IP: when the home IP changes, run `AWS_PROFILE=jannet deployment/aws/new-server.sh allow-ssh <ip>`.
- **Repository clean-up (24 Dec 2026).** Deleted the branches `backup-before-email-fix` and `backup/main-before-author-fix` (kept as a local bundle on Akash's laptop). They held pre-author-fix commits with placeholder authors (`patch-builder@localhost`, `apni-asli@email.com`). The contributors API lists 4 contributors (akashkr1290, sonuyadav2604, shivangi907, nanni123v), which matches every commit on `main`.

---

## Round 4, batch 1: app fixes (25 Dec 2026)

- **One device per account.** A sign-in makes this device the only one (V41 `users.active_session_id`, the refresh-token family id; also claim `ses` in access tokens). The other device stops at its next request with 401 `SESSION_REPLACED`.
  - `POST /auth/login` with `takeOver: false` answers 409 `SESSION_ACTIVE_ELSEWHERE` (details: device, last use) after the right password and before any MFA code. `true` or omitted signs in here, so app versions up to 0.9.1 keep working.
  - Sessions from before V41 stay valid until the next sign-in.
- **No automatic sign-out.** The app cleared the sign-in on any failed renewal, also on a weak connection or a busy server. It now does so only on 401, 403 or 423, and says why. The server also accepts a renewal repeated within 60 seconds by the same device (answer lost on the way, or two browser tabs).
- **Home area.** Registration and My Profile find the city, town or Gram Panchayat from the phone's location or a PIN code (`GET /public/areas/...`, own data only, limited per network) instead of the four placeholder wards of V15. `localBodyCode` is optional in `RegisterRequest` and `UpdateProfileRequest`. It is part of the data export and is removed on erasure.
- **Gate register.** The link opens a web page with a Download PDF button and works for 15 minutes (it was one download within 5 minutes).
- **App.** Back goes to the previous tab and asks before closing the app; signing in clears the pages behind it; Sign out asks first; rating returns one step back; Civic / Society on the first page and at the top of both homes; no Ask Sahayak button over the report form; a new report starts empty, and an unfinished one is offered as Continue or Start new; mobile number fields take 10 digits.
- **Verification in the sandbox.**
  - Database: V1 to V41 EXECUTED on MySQL 8.0.46, no errors.
  - Backend: Maven Central not reachable, so `mvn verify` NOT EXECUTED. The changed classes were compiled and their unit tests run with JUnit against small stand-ins for the Spring classes (96 of 98 passed; the 2 others depend on the PDF library and on Spring annotations that the stand-ins do not have).
  - Flutter: no SDK, so `flutter analyze` / `flutter test` NOT EXECUTED. Syntax and imports of every changed file were checked.

## Round 4, batch 2: NagrikConnect name and themes (25 Dec 2026)

- The app is called **NagrikConnect** in every visible text: app, web page, Android label, OTP
  SMS/e-mail, staff e-mails, notifications, PDFs, CSV, assistant, and all six translations.
  New N logo and icons. Unchanged on purpose: web address, complaint numbers (JN-), database,
  server and repository names, package name and application id, storage keys, user agents.
- **Light theme = light blue, dark theme = green**, on all screens. Choice "Same as device /
  Light / Dark" in Settings, plus a sun/moon button on the first page and the sign-in screens.
  See `docs/UI_DESIGN_SYSTEM.md` section 2.
- The society home has a Settings button.
- No database change and no API change.

## Round 4, batch 3: new first page of the website (25 Dec 2026)

- The website shows a 3D first page (`flutter/web/first_page/`): Civic / Society switch, what you can
  report, how it works, confirming the place, and the society section. Light blue and green themes,
  all seven languages. It is plain HTML in a frame inside the app; `first_page_web.dart` answers its
  messages (sign in, theme, language, privacy, terms).
- The Android app keeps the drawn first page. So do browsers without WebGL, or when the page does not
  answer within 15 seconds.
- Motion stops for people who ask for reduced motion and slows down on weak devices.
- Bills and events are not mentioned, because they are not built yet.
- 3D source: `flutter/tool/first_page_3d/` (three.js, MIT). The built file is committed.
- nginx: `X-Frame-Options` is now `SAMEORIGIN`, so the site can frame its own page; other sites still cannot.
- `scripts/test-local.sh all` runs the backend, AI and Flutter checks with one command, now also the
  society database tests.
- No database change and no API change.

## Round 4, batch 4: society admin side (from 25 Dec 2026)

Rules confirmed by Akash: a unit is not deleted while somebody lives in it; proof is a rent agreement
or electricity bill (no Aadhaar) and is deleted after the decision; a staff invitation works once, for
48 hours, for one mobile number; residents' posts are shown at once unless the Society Admin turns on
approval of every post.

- [x] Part 1, Community Structure: society home regrouped under "Manage Community Structure"; units
  table with block filter, search, residents per unit, edit and delete of units and blocks; CSV file
  upload on the website. New: `PUT` and `DELETE` for `/society/blocks/{id}` and `/society/units/{id}`.
  No database change.
- [x] Part 2, Resident Access: owners and tenants add a photo of the rent agreement or electricity
  bill; the Society Admin sees checks per request, opens the proof, asks for a missing one, and can
  approve an owner or tenant only with a proof. The file is deleted with the decision. Migration V42.
- [x] Part 3, Facility Staff: the Society Admin makes a one-time link for a guard, worker or
  maintenance person and sends it on WhatsApp; the person registers or signs in and joins. New screen
  "Manage Facility Staff" with joined and invited staff. Setting `SOCIETY_WEB_BASE_URL`. Migration V43.
- [x] Part 4, Staff Categories: the Society Admin ticks in a table which work each worker does, and
  adds, changes and removes categories with their time limits. The AI gets each society's own list, so
  complaints also go to added categories. No migration.
- [x] Part 5, Community Board: tabs for notices, polls, events and posts; events with "I will come";
  the Society Admin can approve every post first and keep polls to themselves; one page to approve or
  hide. Society migration V6.
- [x] Part 6, Accounting and Billing: monthly drafts (by hand or automatic) that the Society Admin
  sends, late penalty, UPI straight to the society with a UTR number the admin confirms, cash, cheque
  and bank transfer, receipts as PDF, expenses, and a ledger for all residents that never shows who has
  not paid. No payment gateway. Society migration V7.

## Round 5: people of a flat and app update (27 Dec 2026)

- [x] Co-owner role (invited by the owner, confirmed by the Society Admin), whose family a family member
  is, rights per person (gate, entry codes, daily help and vehicles, paying bills), flat rented out or
  not, last day of the rent agreement, removal by the owner or tenant, invitation links for a flat.
  Migration V44. See docs/SOCIETY_HOUSEHOLD.md.
- [x] Rating of daily help and gate passes. Society migration V8.
- [x] New home for owner, co-owner, tenant and family member, and the page "My flat".
- [x] Update button in the Android app, one signing key for all releases, app files on our own server.
  See docs/APP_UPDATE.md.
- [x] "Who lives here?": the owner or the tenant runs the flat; the owner of a rented flat sees the
  activity without changing it (visitors, daily help, vehicles).
- [x] Civic side "Coming soon" with a passcode, opened for everyone by an administrator in Setup.
  See docs/CIVIC_ACCESS.md. No migration.
- [x] Amenities booking (see "Resident tools").

## Name and logo: the app is called MyNivjan (29 Dec 2026)

- New name **MyNivjan** (nivas = home, jan = people) in every visible text: app, all seven languages,
  website, Android label, OTP, e-mail, notifications, PDFs, assistant and API documentation.
- New logo "Ribbon": two neighbours, blue and orange, whose joined arms make the N. Drawn in
  `jan_logo.dart`; the same mark is in `web/icons`, the first page of the website and the Android icon.
- Android 8 and later get a layered icon (`drawable-anydpi-v26`), so the phone cuts the shape itself.
- Not changed, so that installed apps can update: package id, signing key, `~/.nagrikconnect`,
  server and database names, web address, complaint numbers (`JN-...`).
- The newest app is also at `.../public/app/MyNivjan.apk`; the old `NagrikConnect.apk` address works too.
- No migration.

## Resident tools and phone messages (29 Dec 2026)

- [x] Bell with all messages in the Society side; messages on phones while the app is closed (Firebase,
  needs the one-time setup in docs/PHONE_MESSAGES.md).
- [x] The person is told when a request is approved or refused and when access ends; the Society Admin
  and the flat are told about new requests; an SOS reaches the own household too.
- [x] Buttons a family member has no right for are hidden; leaving a flat by oneself; the owner sees
  repairs of a rented flat.
- [x] Contacts, regular guest codes, expected deliveries, moving in or out, pay for daily help,
  amenities booking. Society migration V9. See docs/SOCIETY_RESIDENT_TOOLS.md.
- [x] A release uses the ai-service image of the release before when nothing in it changed.

## Guard tools, Civic lock and e-mails (30 Dec 2026)

- [x] Guard: gate opens first, search, several flats for one delivery, known visitors, QR codes, "inside
  too long", SOS alarm with sound, handover, reports with photo, rounds. Society migration V10.
  See docs/SOCIETY_GUARD.md.
- [ ] Guard without internet: entries saved on the phone and sent later.
- [x] Civic is closed again for everybody (platform migration V45); the passcode now works for 12 hours
  and can be ended earlier. See docs/CIVIC_ACCESS.md.
- [x] Every e-mail has the MyNivjan look and a plain text part (EmailPage.java); the code stands in a
  big box and the text says what it is for.

## Society Admin, part A (31 Dec 2026)

- [x] Home with what waits, the bills and who is inside; tabs People, Money, Repairs, All tools.
- [x] People and flats with search; members with search; visitor register of any of the last 90 days.
- [x] Facilities: kinds, photo, rules, deposit, places, approval, monthly limit, late bills, closed days.
  Society migration V11. See docs/SOCIETY_ADMIN.md.
- [x] A Society Admin is removed only with a second yes; member changes are in the society's audit log.
- [x] Part B: booking money in the ledger, dues of all months, extra charges, part payment, other income,
  budget, staff attendance and salary. Society migration V12. See docs/SOCIETY_BILLING.md.
- [x] Part C: notices to chosen people with a seen count, machines and services, documents, meetings with
  voting, month report with files, Treasurer and Committee, second yes for big expenses. Migration V46,
  society migration V13. See docs/SOCIETY_OFFICE.md.
- [x] Civic opened with the passcode locks again when the person goes to the Society side.