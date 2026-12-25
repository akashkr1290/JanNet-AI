# JanNet Society: workers and community (Section 5)

UI: Figma file "JanNet Society - App screens", page "Workers and community
(Section 5)" (8 phone screens). Society database migration: `V4__workforce_community.sql`.
Postman: folder "24. JanNet Society workers and community (Sections 5 and 7)".

## Worker duty and attendance

| Who | What |
| --- | --- |
| Worker, maintenance team, guard | Start duty inside the society boundary (the phone's location is checked), end duty. Today's minutes, days this month, open jobs. |
| Guard, Society Admin | Mark workers and the maintenance team in and out at the gate (starts and ends their duty). Written to the audit log. |
| Everyone | A duty still open after 16 hours ends by itself (`ended_via = AUTO`). |

- `staff_duty` is the attendance register: one row per duty period with who
  started and ended it and how (`SELF`, `GUARD`, `AUTO`). Kept for
  `SOCIETY_RETENTION_DAYS` (400 by default).

## Live map of workers

- While a worker is on duty and the Duty screen is open, the app sends the
  phone's location every 2 minutes (`POST /society/duty/location`).
- A point is **kept only when the worker is on duty and inside the society
  boundary** (boundary radius plus 50 m for GPS error), at most one a minute.
  All points of a duty are deleted when the duty ends, and every point is
  deleted after 24 hours. Residents, guards and other workers never see them.
- The maintenance team and the Society Admin see workers on duty (`GET
  /society/workers/live`): trade, open jobs, last seen; the position only when
  the last point is under 15 minutes old. The app draws them to scale inside
  the boundary (no map tiles are loaded).
- The boundary: the Society Admin's setting (centre from their phone, radius
  50 to 2000 m, `PUT /society/geofence`), else the society's location with
  300 m. Without either, duty works but no location is shared.
- Not in this section: sharing from a closed app (a background location
  service needs store review on Android and iOS).

## Daily help (maid, cook, driver, nanny, cleaner)

- A resident adds a person to their flat by name, mobile number and type. The
  same mobile number in another flat is **linked, not added twice**; each
  person has one 6-digit gate code that stays the same. At most 10 per flat;
  blocked mobile numbers are refused.
- The guard finds them by code or name and marks them in and out. Flats with
  notifications on are told ("Maid Sunita came in at 8:10 AM"). Visits still
  open after 14 hours are closed by themselves.
- Residents see only their own flats, the gate code, who is inside and the
  days present per month (Indian dates). Guards see every flat the person works in.
- When the last flat removes a person, they are removed and the code stops
  working; their old visits stay for the attendance history.

## Community board

| Kind | Who posts | Notes |
| --- | --- | --- |
| Notice | Society Admin | Pinned, every member alerted, not checked by the AI |
| Post | Any approved member | Comments |
| Poll | Any approved member | 2 to 6 options, closes 1 hour to 30 days ahead (default 3 days), one vote per member (can change until it closes). The Society Admin can keep polls to themselves |
| Event | Society Admin | Day, time and place; every member alerted; "I will come" until it starts. Only the number of people coming is shown |

- Member posts and comments are checked by ai-service (`POST
  /api/v1/ai/society/moderate`): fixed rules for abuse (English, Hindi,
  Hinglish), threats, spam and ID numbers (Aadhaar, card, PAN); Gemini as a
  second opinion only when `SOCIETY_MODERATION_USE_GEMINI=true` (default off).
- A flagged post or comment is **HELD**: only its author and the Society Admin
  see it, and the Society Admin is alerted. The Society Admin approves or
  hides it on the page "Review posts". If ai-service cannot be reached, the
  post is shown; the Society Admin can still hide it.
- With "Approve every post first" on (default off), every post and poll of a
  member is HELD until the Society Admin approves it.
- Limits per person: 10 posts and 60 comments a day (HTTP 429 above).
- Deleted and hidden posts are removed for good after 30 days.

## Endpoints

| Method and path | Who |
| --- | --- |
| `GET /api/v1/society/duty/me` | Worker, maintenance, guard |
| `POST /api/v1/society/duty/start`, `/end`, `/location` | Worker, maintenance, guard |
| `GET /api/v1/society/staff`, `POST /staff/{membershipId}/in`, `/out` | Guard, Society Admin |
| `GET /api/v1/society/workers/live` | Maintenance, Society Admin |
| `GET /api/v1/society/geofence`, `PUT` | Any member / Society Admin |
| `GET /api/v1/society/daily-help`, `POST` | Resident |
| `DELETE /api/v1/society/daily-help/{helperId}/flats/{unitId}`, `PUT .../notify` | Resident of that flat |
| `GET /api/v1/society/daily-help/{helperId}/attendance?month=2026-12` | Linked flat, guard, Society Admin |
| `GET /api/v1/society/daily-help/gate?q=`, `/inside`, `POST /{helperId}/in`, `/out` | Guard, Society Admin |
| `GET /api/v1/society/community/posts`, `POST` | Any member (NOTICE and EVENT: Society Admin) |
| `POST /api/v1/society/community/posts/{postId}/coming` | Any member |
| `GET /api/v1/society/community/settings`, `PUT` | Any member / Society Admin |
| `GET /api/v1/society/community/posts/{postId}`, `DELETE` | Any member / author or Society Admin |
| `POST /api/v1/society/community/posts/{postId}/vote`, `/comments` | Any member |
| `POST /api/v1/society/community/posts/{postId}/pin`, `/moderate`, `POST /comments/{commentId}/moderate`, `GET /review` | Society Admin |
| `DELETE /api/v1/society/community/comments/{commentId}` | Author or Society Admin |

## Settings

| Variable | Default | Meaning |
| --- | --- | --- |
| `SOCIETY_HOUSEKEEPING_INTERVAL_MS` | 600000 | How often the Section 5 and 7 clean-up runs |
| `SOCIETY_RETENTION_DAYS` | 400 | Attendance, daily help visits and the audit log are kept this long |
| `SOCIETY_MODERATION_USE_GEMINI` (ai-service) | false | Gemini second opinion on community posts |

## Tests

- Backend: `DutyServiceTest`, `DailyHelpServiceTest`, `CommunityServiceTest`,
  `WorkforceRulesTest`, `AiServiceClientModerationTest`, and
  `SocietyWorkforceMysqlTest` (real MySQL; skipped without
  `SOCIETY_PROVISIONER_USERNAME`).
- ai-service: `tests/test_society_moderation.py`.
- Flutter: `test/features/society/workforce/`, `test/features/society/community/`.
