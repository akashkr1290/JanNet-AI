# JanNet Society: onboarding (Section 2)

How a society gets onto JanNet: the Super Admin creates it, its Society Admin
adds blocks and flats, residents find it and ask to join, and the admin (or
the flat owner) approves them. Builds on [SOCIETY_FOUNDATION.md](SOCIETY_FOUNDATION.md).

## The flow

1. **Super Admin** (app: Admin home, Societies button) creates the society.
   The backend creates its own database and MySQL user (Section 1).
2. Super Admin names the first **Society Admin**: searches an existing
   account by mobile number or name.
3. **Society Admin** logs in, picks the society, opens **Flats** and adds
   blocks and flats (generator or CSV list).
4. Society Admin adds **staff** (guard, worker, maintenance, another Society
   Admin) by mobile number from **Members**. Staff are approved at once.
5. A **resident** taps **My society** on the citizen home, finds the society
   by name or PIN code, picks the flat or villa and chooses owner, tenant or
   family member. The request is PENDING.
6. The request is approved by:
   - **Owner** requests: the Society Admin.
   - **Tenant / family** requests: the Society Admin or an approved owner of
     that same flat.
   The Society Admin approves an **owner** or **tenant** only with a proof (see below). The flat's
   owner vouches for a tenant and needs none; family members need none.
7. Once approved, the resident enters the society. From then on the app opens
   the mode chosen last time (Public or that society) on this device.

## Adding flats

| Way | Example | Rule |
| --- | --- | --- |
| By floor | prefix `A-`, floors 1 to 12, 4 per floor | `A-101 ... A-1204`; floor 0 is `G` (`A-G01`) |
| Number series | prefix `V-`, 1 to 40, type VILLA | `V-1 ... V-40` |
| Paste list (CSV) | `B-101,Tower B,FLAT,1` | `label,block,type,floor`; only label required; header line skipped; missing blocks are created |

- At most 2000 flats per generator call and 5000 lines per CSV.
- A label that already exists is skipped, not duplicated, so running the same
  generator twice is safe.
- With any error in a CSV nothing is saved; every faulty line is listed so it can be corrected.
- On the website the CSV can also be chosen or dropped as a file; in the Android app it is pasted.
- Demo lists for testing: `database/society-demo/` (96 flats in two towers, 40 villas).

## Changing and deleting

- **Unit:** number, block, type and floor can be changed. A new number is also shown for its members,
  vehicles, daily help, active guest codes and complaints. The gate register keeps the number it was
  written with.
- **Delete a unit:** refused (409) while somebody lives there or a join request is open. Its vehicle
  list and daily help links are removed and its active guest codes stop working. Old complaints and
  visitor records are kept.
- **Delete a block:** refused (409) while it has units.
- Every change and deletion is written to the society's audit log.

## Who sees which tabs (society home)

| Role in the society | Tabs |
| --- | --- |
| Society Admin | Home, Queue, Flats, Members, My roles |
| Owner, co-owner, tenant, family | Home, Helpdesk, Visitors, Community, My flat (people, rights, requests: `SOCIETY_HOUSEHOLD.md`) |
| Guard, worker, maintenance | Home, their own tabs, My roles |

Somebody with a staff role who also lives in the society gets My flat in place of My roles.

The tabs only decide what is shown. Every endpoint checks the role again on
the server.

## API added in this section

Calls under `/api/v1/society/**` need the **society token** from
`POST /api/v1/societies/{societyId}/enter`, not the login token.

| Method and path | Who | Purpose |
| --- | --- | --- |
| `GET /api/v1/societies/search?q=` | Any logged-in person | Find ACTIVE societies by name or PIN code (2+ characters, at most 20 results) |
| `GET /api/v1/societies/{societyId}/units?q=` | Any logged-in person | Flats of that society to pick from |
| `POST /api/v1/societies/{societyId}/join` | Any logged-in person | `{"unitId", "role": OWNER/TENANT/FAMILY, "familyOf": OWNER/TENANT}` (familyOf only for FAMILY); creates a PENDING request |
| `POST /api/v1/societies/memberships/{id}/cancel` | Requester | Cancel own PENDING request |
| `GET /api/v1/society/blocks` | Any member of the society | Blocks with flat counts |
| `POST /api/v1/society/blocks` | Society Admin | `{"name", "kind": TOWER/PHASE/LANE/OTHER}` |
| `PUT /api/v1/society/blocks/{id}` | Society Admin | `{"name", "kind"}` |
| `DELETE /api/v1/society/blocks/{id}` | Society Admin | Only an empty block |
| `GET /api/v1/society/units?blockId=&q=` | Any member of the society | Units (at most 1000); `blockId=none` for units without a block; `residents` and `waiting` only for the Society Admin |
| `PUT /api/v1/society/units/{id}` | Society Admin | `{"label", "blockId", "unitType", "floor"}`, all replaced |
| `DELETE /api/v1/society/units/{id}` | Society Admin | Only a unit without residents and open requests |
| `POST /api/v1/society/units` | Society Admin | One unit |
| `POST /api/v1/society/units/generate` | Society Admin | FLOORS or SERIES generator |
| `POST /api/v1/society/units/import` | Society Admin | `{"csv": "..."}` |
| `GET /api/v1/society/members?status=` | Society Admin, owner, co-owner, tenant | Requests (default PENDING) or members (APPROVED) |
| `POST /api/v1/society/members/{id}/approve` | Society Admin, or who manages the person (`SOCIETY_HOUSEHOLD.md`) | Approve |
| `POST /api/v1/society/members/{id}/reject` | Same | Reject |
| `POST /api/v1/society/members/{id}/remove` | Same | Remove; an admin cannot remove their own admin role, and another admin only with a second yes (`SOCIETY_ADMIN.md`) |
| `POST /api/v1/society/members/staff` | Society Admin | `{"mobileNumber", "role"}` for an existing account, added at once |

Postman: folder **21. JanNet Society (Sections 1-2)** in
`postman/JanNet_AI.postman_collection.json` (variables `societyId`,
`societyToken`, `unitId`, `blockId`, `membershipId`).

## Proof of the flat

- The person adds a photo of the **rent agreement** or **electricity bill**, with the request or later.
  Aadhaar and other identity documents are never asked for.
- Only the Society Admin of that society can open it, through a link that works for 5 minutes. Every
  look is written to the platform audit log (`SOCIETY_PROOF_VIEWED`).
- The file is deleted when the request is approved, rejected, cancelled or removed. `ProofSweepJob`
  runs every hour: it retries files storage refused to delete, and deletes proofs of requests nobody
  decided for 30 days.
- Before approving, the admin sees: mobile or e-mail verified, whether the flat already has an owner,
  and the proof. "Ask for proof" sends the person a notification (at most one an hour).

| Method and path | Who | Purpose |
| --- | --- | --- |
| `POST /api/v1/societies/memberships/{id}/proof` | Requester | Multipart `proofType` (RENT_AGREEMENT, ELECTRICITY_BILL) and `photo` (JPEG, PNG or WebP, 5 MB) |
| `GET /api/v1/society/members/{id}/proof` | Society Admin | `{"proofType", "url", "addedAt"}` |
| `POST /api/v1/society/members/{id}/ask-proof` | Society Admin | Ask the person for a proof |

## Staff invitations

- The Society Admin enters a role (guard, worker, maintenance) and a mobile number and gets a link
  `<web address>/#/join/XXXX-XXXX-XXXX` to send on WhatsApp. The person may not have an account yet.
- The link works **once**, for **48 hours**, and only for an account with that mobile number. A new link
  for the same number and role replaces the earlier one. The admin can cancel an open invitation.
- Only the SHA-256 hash of the code is stored, so the link is shown once and cannot be read again.
- Opening the link shows the society, the role and the last 4 digits of the number. A new person
  registers with name, that number, e-mail (the verification code goes there) and password, signs in and
  joins. In the Android app the link or code is entered under "Join your society".
- A wrong, used, cancelled and expired code get the same answer (404), and look-ups are limited per network.
- The society's admins are notified when somebody joins. `InvitationSweepJob` deletes an invitation 30
  days after it ended.
- Web address: `SOCIETY_WEB_BASE_URL`; when empty, the first address of `CORS_ALLOWED_ORIGINS`.

| Method and path | Who | Purpose |
| --- | --- | --- |
| `POST /api/v1/society/invitations` | Society Admin | `{"mobileNumber", "role"}`; answer has `code`, `link` and `shareText`. At most 50 a day |
| `GET /api/v1/society/invitations` | Society Admin | Open invitations, without the link |
| `POST /api/v1/society/invitations/{id}/cancel` | Society Admin | Cancel |
| `GET /api/v1/public/society-invitations/{code}` | Everyone | Society, role, last 4 digits |
| `POST /api/v1/societies/invitations/{code}/accept` | Signed-in person with that number | Join |

## Database changes

- Platform database: `V43__society_staff_invitations.sql` adds `society_invitations`.
- Platform database: `V42__resident_proof.sql` adds `proof_type`, `proof_key`, `proof_added_at` and
  `proof_requested_at` to `society_memberships`.

- Platform database: `V40__society_search_index.sql` (indexes for search by
  name and PIN code). No new tables.
- Society databases: none. Blocks and units already exist from
  `database/society-migrations/V1__society_core.sql`.
- The pending Sahayak insights patch must now use **V46** or later (V45 is taken).

## Privacy

- Search only returns ACTIVE societies with name, city, state and PIN code.
  The database name is never shown.
- Member lists show a mobile number's last 4 digits only.
- A person from another society gets 404 for any membership id that is not
  in the society of their token.

## Tests

Backend (run on the laptop with Maven, and in CI):

- `SocietyDirectoryServiceTest`, `SocietyStructureServiceTest`,
  `SocietyMemberServiceTest`, `UnitLabelGeneratorTest`, `UnitCsvParserTest`
- `SocietyStructureMysqlTest`: real MySQL (skipped when
  `SOCIETY_PROVISIONER_USERNAME` is not set)

Flutter:

- `test/features/society/society_api_test.dart`
- `test/features/society/admin_societies_screen_test.dart`
- `test/core/l10n/translator_test.dart` (same keys in all six languages)

## Manual check on a laptop

1. Log in as the Super Admin, open Societies, create "Demo Greens"
   (code `demo_greens`), and make a test citizen its Society Admin.
2. Log in as that citizen, pick Demo Greens, open Flats: add block "Tower A",
   then By floor with `A-`, floors 1 to 4, 4 per floor (16 flats).
3. Paste `database/society-demo/demo_greens_units.csv` in Paste list: the 16
   existing Tower A labels are skipped, the rest are added.
4. Log in as a second citizen, My society, Join your society: find
   "demo", pick A-101, Owner, send.
5. Back as the Society Admin: Members, Requests, Approve.
6. Second citizen: My society shows Demo Greens; it opens the society home.
