# JanNet Society: gate and visitors (Section 4)

Tools of the guard added later (several flats, search, SOS alarm, handover, reports, rounds): `SOCIETY_GUARD.md`.

The guard writes every visitor and vehicle in the gate register. A visitor
goes in only with the flat's yes (in the app or on a phone call), a one-time
code the resident made in advance, or as a resident's own listed vehicle.
Guards and the Society Admin download the register of any day as a PDF. Any
member can press SOS. Builds on [SOCIETY_FOUNDATION.md](SOCIETY_FOUNDATION.md),
[SOCIETY_ONBOARDING.md](SOCIETY_ONBOARDING.md) and
[SOCIETY_HELPDESK.md](SOCIETY_HELPDESK.md).

UI design: Figma file **JanNet Society - App screens**, page **Gate
(Section 4)** (team account "jennet ai"): guard desk, log a visitor, visitor
at the gate (resident), pre-approve a guest, my vehicles, SOS. The Flutter
screens follow it with the same JanNet colours.

## Flow

```
Guard logs a visitor (GUEST, DELIVERY, CAB, SERVICE) for a flat, optional photo and vehicle number
   blocked mobile or vehicle number -> 409 with the Society Admin's reason (not logged)
   -> WAITING; the flat's residents get an alert (in-app, push when configured)
Resident answers in the app:
   APPROVE        -> INSIDE (approved_via RESIDENT)
   DENY           -> DENIED
   LEAVE_AT_GATE  -> PARCEL_AT_GATE (deliveries) -> guard marks PARCEL_COLLECTED
No answer for 2 minutes: the guard sees the residents' mobile numbers and phones them
   LET_IN (note: who agreed) -> INSIDE (approved_via CALL); TURN_AWAY -> DENIED; KEEP_PARCEL
No answer for 30 minutes -> NO_ANSWER (sweep)
Guest with a code: guard enters the 6-digit code -> INSIDE (approved_via PASS), code used up, resident told
Resident's own listed vehicle: guard types or photographs the plate -> INSIDE (approved_via OWN_VEHICLE)
INSIDE -> LEFT when the guard marks the exit
```

One answer wins: if the flat and the guard answer at the same moment, the
second gets 409 and sees the first answer after a refresh.

## Who sees what

| Role | Tab | Sees | Can do |
| --- | --- | --- | --- |
| Guard | Gate | Waiting, inside, parcels, today's register, block list, open SOS | Log visitors, decide after a call, use codes, read plates, let resident vehicles in, mark exits and parcels, download the PDF, acknowledge and resolve SOS |
| Society Admin | Gate (from Home) | Same as the guard, plus every resident vehicle | Same as the guard, plus block or unblock numbers |
| Owner, tenant, family | Visitors | Visitors of their own flats (never the visitor's mobile number), their codes and vehicles | Approve, deny, leave at gate, make and cancel codes, list vehicles, SOS |
| Maintenance, worker | Home | Their own SOS alerts | SOS |

The flat's residents' mobile numbers are shown to the guard only while a
visitor for that flat is waiting.

## Visitor codes

- A resident makes a code for a guest of their own flat: guest name, type,
  people (1-20), optional vehicle number, start time (Indian time, default
  now, at most 30 days ahead) and 1-72 hours (default 12).
- The code is 6 digits, works once, from 30 minutes before the start until
  the end. The app shares a ready message ("Your entry code for ... 482913.
  Valid 06 Dec, 6:00 PM to 10:00 PM ...").
- A person can have at most 20 waiting codes. Codes past their window become
  EXPIRED (sweep). The resident can cancel a code until it is used.

## Vehicles and number plates

- Residents list their flat's vehicles (car, bike or other, at most 6 per
  flat). A number can be listed once in the society.
- The guard types a number or takes a photo of the plate. ai-service
  (`POST /api/v1/ai/society/plate`, Tesseract OCR + Indian plate rules) reads
  it; the photo is not stored. If ai-service is off or fails, the guard types
  the number.
- A listed vehicle goes in without asking the flat and is still written in the
  register. The check also shows if the number is blocked or inside now.

## Block list

The Society Admin blocks a mobile number and/or a vehicle number with a
reason. A blocked number cannot be logged as a visitor, enter with a code or
enter as a resident vehicle. Guards see the list. Lifting a block keeps its
history row (is_active false).

## SOS

Any approved member presses SOS (optional words). Every guard and Society
Admin is alerted at once with the person's name and flat. A guard
acknowledges ("on the way") and resolves it with a note; the person who
raised it is told each time. Pressing again returns the open alert.

## Daily PDF

`GET /api/v1/society/gate/register.pdf?date=YYYY-MM-DD` (guard desk) returns
the register of one Indian calendar day: in and out times in Indian time,
visitor, type, flat, vehicle, who let them in and the status, with totals.
Visitors' mobile numbers are not printed.

The app asks `POST /api/v1/society/gate/register/pdf-link?date=` for a link
(`/api/v1/public/society-reports/<token>`) and opens it in the phone's
browser. It shows the register as a web page with a **Download PDF** button
(`.../<token>/pdf`), because phone browsers save a PDF at once instead of
showing it. The link is random, works for 15 minutes, and is kept in server
memory only (a restart just means asking again). SecurityConfig allows those
two paths without login.

## Notifications

`SocietyAlerts` saves the in-app notification and, when push is configured on
the server (`app.notification.push.enabled` and the Firebase credentials file,
the same switch as civic push), sends a push to every registered device of the
person, unless they turned push off. Used for visitors at the gate, a guest
arriving with a code, a guard letting someone in after a call, and SOS. The
Flutter app does not register Firebase devices yet (it needs the team's
Firebase project files); until then the app checks for waiting visitors every
few seconds while it is open, and the guard phones the flat after 2 minutes.

## Privacy and retention

- No ID card scans. One optional visitor photo, re-encoded without EXIF,
  shown only through 15-minute links.
- After `app.society.gate.retention-days` (90) the sweep deletes register
  rows and their photos, used or ended codes and resolved SOS alerts. A photo
  storage refuses to delete keeps its row until a later run succeeds. With S3
  storage the server role needs `s3:DeleteObject`.
- Residents never see a visitor's mobile number. The PDF leaves it out.

## API (society token)

| Method | Path | Who |
| --- | --- | --- |
| GET | /api/v1/society/gate/desk | Guard desk |
| POST | /api/v1/society/gate/entries (multipart) | Guard desk |
| GET | /api/v1/society/gate/entries/{id} | Guard desk, resident of the flat |
| POST | /api/v1/society/gate/entries/{id}/decision | Resident of the flat |
| POST | /api/v1/society/gate/entries/{id}/guard-decision | Guard desk |
| GET | /api/v1/society/gate/entries/{id}/contacts | Guard desk (WAITING only) |
| POST | /api/v1/society/gate/entries/{id}/exit | Guard desk |
| POST | /api/v1/society/gate/entries/{id}/collected | Guard desk |
| GET | /api/v1/society/gate/register?date= | Guard desk |
| GET | /api/v1/society/gate/register.pdf?date= | Guard desk |
| POST | /api/v1/society/gate/register/pdf-link?date= | Guard desk |
| GET | /api/v1/public/society-reports/{token} | Anyone with the link, 15 minutes (web page) |
| GET | /api/v1/public/society-reports/{token}/pdf | Anyone with the link, 15 minutes (PDF) |
| GET | /api/v1/society/gate/waiting | Resident |
| GET | /api/v1/society/gate/my-visitors?days= | Resident |
| POST, GET | /api/v1/society/gate/passes | Resident |
| POST | /api/v1/society/gate/passes/{id}/cancel | Resident who made it |
| GET | /api/v1/society/gate/passes/check?code= | Guard desk |
| POST | /api/v1/society/gate/passes/use | Guard desk |
| GET, POST | /api/v1/society/gate/vehicles | Resident (Society Admin: all) |
| DELETE | /api/v1/society/gate/vehicles/{id} | Resident of the flat, Society Admin |
| GET | /api/v1/society/gate/vehicles/check?plate= | Guard desk |
| POST | /api/v1/society/gate/vehicles/read-plate (multipart) | Guard desk |
| POST | /api/v1/society/gate/vehicles/enter | Guard desk |
| GET | /api/v1/society/gate/blocklist | Guard desk |
| POST, DELETE | /api/v1/society/gate/blocklist | Society Admin |
| POST, GET | /api/v1/society/sos | Any member |
| POST | /api/v1/society/sos/{id}/acknowledge, /resolve | Guard desk |

Guard desk = GUARD or SOCIETY_ADMIN. Postman: folder **23. JanNet Society gate
(Section 4)** (variables gateEntryId, gatePassId, gatePassCode, gateVehicleId,
gateReportToken, sosAlertId).

## Data

Society migration `V3__gate.sql` (every society database):
`resident_vehicles`, `visitor_passes`, `gate_entries` (the register; number
shown as GE-0042), `gate_blocklist`, `sos_alerts`. No platform migration.

## Settings

| Key | Env | Default |
| --- | --- | --- |
| app.society.gate.retention-days | SOCIETY_GATE_RETENTION_DAYS | 90 |
| app.society.gate.no-answer-minutes | SOCIETY_GATE_NO_ANSWER_MINUTES | 30 |
| app.society.gate.sweep-interval-ms | SOCIETY_GATE_SWEEP_INTERVAL_MS | 300000 |
| (ai-service) society_plate_gemini_fallback | SOCIETY_PLATE_GEMINI_FALLBACK | false |

## Tests

- Backend: `GateRulesTest`, `GateServiceTest`, `VisitorPassServiceTest`,
  `VehicleServiceTest`, `BlocklistServiceTest`, `SosServiceTest`,
  `GateReportTest`, `GateSweepTest`, `SocietyAlertsTest`,
  `LocalStorageDeleteTest`, `AiServiceClientPlateTest`, and
  `SocietyGateMysqlTest` (real society database; needs
  SOCIETY_PROVISIONER_USERNAME).
- ai-service: `tests/test_society_plate.py`.
- Flutter: `test/features/society/gate/`.

## Manual check on a laptop

1. Apply Sections 2, 3 and 4, start the stack, create a society, add flat
   A-101, approve an owner for it and add a guard (Members, by mobile number).
2. Guard: Gate tab, **Log visitor**: Delivery, "Ravi", Swiggy, flat A-101.
3. Owner (another browser or phone): the waiting banner appears within a few
   seconds; tap **Let in**. The guard's desk shows Ravi inside; **Mark exit**.
4. Log another visitor and do not answer: after 2 minutes the guard sees
   **Call flat** with the owner's number; choose **Let in after call** and write
   who agreed.
5. Owner: Visitors tab, **Pre-approve guest**: share the code. Guard:
   **Enter code**: the guest goes in; the owner gets "came in with your code".
6. Owner: **My vehicles**, add UP32AB1234. Guard: **Vehicle**: type the
   number (or photograph a plate): "Resident vehicle, A-101"; **Let in**.
7. Society Admin: block 9123456780; the guard cannot log that number.
8. Owner: **SOS**. Guard: the SOS banner; **On my way**, then **Resolve**.
9. Guard: **View today's register** opens it in the browser; **Download PDF** there saves the file.
