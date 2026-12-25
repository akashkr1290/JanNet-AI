# JanNet Society: helpdesk complaints (Section 3)

Residents report problems at home or in the society, in their own language.
JanNet AI picks the team (category); the maintenance team gives the job to a
worker of that trade; the worker fixes it and adds an after photo; only the
resident who filed it closes it. Builds on
[SOCIETY_FOUNDATION.md](SOCIETY_FOUNDATION.md) and
[SOCIETY_ONBOARDING.md](SOCIETY_ONBOARDING.md).

UI design: Figma file **JanNet Society - App screens**, page **Helpdesk
(Section 3)** (team account "jennet ai"): resident list, new complaint,
complaint detail, maintenance queue, pick category, assign worker, worker
jobs, mark as fixed. The Flutter screens follow it and use the same JanNet
colours (Figma variables collection "JanNet tokens").

## Flow

```
Resident files (flat from their approved membership, FLAT or COMMON, text, 0-3 photos)
   -> ai-service /api/v1/ai/society/categorize
        sure     -> OPEN (time limit starts)          -> team notified
        not sure -> NEEDS_CATEGORY (team picks it)     -> team notified
Maintenance team: pick category (if needed), assign worker (suggested: right trade, fewest open jobs)
   -> ASSIGNED (worker and resident notified)
Worker: Start work -> IN_PROGRESS; Mark as fixed (after photo required) -> RESOLVED (resident notified)
Resident: Close (rating 1-5 optional) -> CLOSED
          Reopen (reason, at most 3 times) -> ASSIGNED again, new time limit (worker notified)
No answer for 3 days after RESOLVED -> CLOSED automatically (closed_by AUTO)
Past the category time limit -> flagged as escalated, Society Admins notified
Before work starts the resident may Cancel -> CANCELLED
```

Only the person who filed a complaint can close, reopen or cancel it. Staff
get 403; anyone else (and other residents) get 404, as if it did not exist.

## Who sees what

| Role | Tab | Sees | Can do |
| --- | --- | --- | --- |
| Owner, tenant, family | Helpdesk | Own complaints only | File, cancel, close, rate, reopen |
| Maintenance team | Queue, Workers | Every complaint, filer's name, AI summary | Pick category, assign or reassign |
| Society Admin | Queue (+ Workers from Home) | Same as maintenance | Same, plus set worker trades and categories |
| Worker | My jobs | Only jobs given to them (flat and description, never phone numbers) | Start, mark fixed |

## Categories and time limits (society database, editable per society)

| Code | Name | Time limit |
| --- | --- | --- |
| PLUMBING | Plumbing | 24 h |
| ELECTRICAL | Electrical | 24 h |
| LIFT | Lift | 8 h |
| CLEANING | Cleaning | 24 h |
| SECURITY | Security | 4 h |
| PARKING | Parking | 48 h |
| WATER | Water supply | 12 h |
| OTHER | Other | 72 h |

The time limit counts from filing. Reopening starts a new one.

The Society Admin adds, changes and removes categories under "Define Staff Categories":

- At most 20 in use, each name once. A changed time limit counts for complaints filed or reopened after it.
- A category with open complaints cannot be removed. A removed one is only switched off (`is_active`) and
  taken from every worker, so old complaints keep its name; adding the same name switches it on again.
- `OTHER` stays and keeps its name: it takes everything that fits nowhere else.
- New categories get a code like `C_4F2A90B1C7DE`. Every change is in the society's audit log.

## AI category (ai-service)

- `POST /api/v1/ai/society/categorize` with the internal key; Gemini reads the
  text in any language. Photos from inside homes go to Gemini only with
  `SOCIETY_SEND_PHOTOS_TO_GEMINI=true` (default off: open team decision on
  the free tier).
- The backend sends the society's own list (`categories`: code and name) with every complaint, so the AI
  also uses added and renamed categories. Without Gemini an added category is found by the words of its name.
- Below `SOCIETY_CATEGORY_MIN_CONFIDENCE` (0.6) the complaint waits as
  NEEDS_CATEGORY. Without Gemini (no key, timeout, quota) a keyword list in
  English, Hindi and Hinglish answers, and weak matches also wait.
- The backend never blocks filing on AI: if ai-service is down the complaint
  is saved as NEEDS_CATEGORY.

## API (society token)

| Method and path | Who | Purpose |
| --- | --- | --- |
| `GET /api/v1/society/helpdesk/categories` | Any member | Categories and time limits |
| `POST /api/v1/society/helpdesk/categories` `{"name","slaHours"}` | Society Admin | Add a category (time limit 1 to 720 hours) |
| `PUT /api/v1/society/helpdesk/categories/{code}` `{"name","slaHours"}` | Society Admin | Change it |
| `DELETE /api/v1/society/helpdesk/categories/{code}` | Society Admin | Remove it |
| `POST /api/v1/society/helpdesk/complaints` (multipart: unitId, locationType, description, photos 0-3) | Resident of that flat | File |
| `GET /api/v1/society/helpdesk/complaints/mine?group=ACTIVE\|RESOLVED\|CLOSED` | Anyone | My complaints |
| `GET /api/v1/society/helpdesk/complaints/{id}` | Filer, staff, its worker | Detail with photos (15-minute links), history, allowed actions |
| `POST .../complaints/{id}/cancel` | Filer | Before work starts |
| `POST .../complaints/{id}/close` `{"rating","comment"}` | Filer | RESOLVED to CLOSED |
| `POST .../complaints/{id}/reopen` `{"reason"}` | Filer | RESOLVED back to the worker |
| `GET /api/v1/society/helpdesk/queue?status=ACTIVE\|ALL\|<status>&escalated=true` | Staff | The queue |
| `POST .../complaints/{id}/category` `{"categoryCode"}` | Staff | Pick or change the category |
| `GET .../complaints/{id}/workers` | Staff | Ranked workers, one suggested |
| `POST .../complaints/{id}/assign` `{"workerMembershipId"}` | Staff | Assign or reassign |
| `GET /api/v1/society/helpdesk/workers` | Staff | Workers, trades, open jobs |
| `PUT /api/v1/society/helpdesk/workers/{membershipId}/trades` `{"categoryCodes"}` | Society Admin | Set trades |
| `GET /api/v1/society/helpdesk/jobs?group=TODO\|DONE` | Worker | My jobs |
| `POST .../complaints/{id}/start` | Its worker | ASSIGNED to IN_PROGRESS |
| `POST .../complaints/{id}/resolve` (multipart: note, photos 1-3) | Its worker | Mark fixed |

`GET /api/v1/societies/mine` now also returns `unitId` (the flat to file for).

Postman: folder **22. JanNet Society helpdesk (Section 3)** in
`postman/JanNet_AI.postman_collection.json` (variable `societyComplaintId`).

## Data

- Society migration `V2__helpdesk.sql` (every society database):
  `helpdesk_categories`, `worker_trades`, `complaints`, `complaint_media`
  (storage keys only), `complaint_events` (history).
- Photos are checked by their real bytes and stripped of EXIF (same as civic
  photos), stored under `society/<society id>/helpdesk/<complaint id>/`, and
  shown only through short-lived links.
- Notifications go to the existing in-app list (platform database) with only
  the society name, the HD number, the flat and the category.
- No platform migration in this section.

## Settings

| Variable | Default | Meaning |
| --- | --- | --- |
| `SOCIETY_HELPDESK_AUTO_CLOSE_DAYS` | 3 | Days after RESOLVED before automatic closing |
| `SOCIETY_HELPDESK_SWEEP_INTERVAL_MS` | 900000 | How often the time-limit and auto-close job runs |
| `SOCIETY_CATEGORY_MIN_CONFIDENCE` (ai-service) | 0.6 | Below this the team picks the category |
| `SOCIETY_SEND_PHOTOS_TO_GEMINI` (ai-service) | false | Send the first photo to Gemini |

## Tests

- Backend: `HelpdeskRulesTest`, `HelpdeskCategorizerTest`, `HelpdeskServiceTest`,
  `HelpdeskMaintenanceServiceTest`, `HelpdeskWorkerServiceTest`,
  `HelpdeskSweepTest`, `SocietyNotifierTest`,
  `AiServiceClientSocietyCategorizeTest`, and `SocietyHelpdeskMysqlTest`
  (real MySQL; skipped without `SOCIETY_PROVISIONER_USERNAME`).
- ai-service: `tests/test_society_category.py` (38 tests).
- Flutter: `test/features/society/helpdesk/*`.

## Manual check on a laptop

1. As the Society Admin of Demo Greens: Members, Add staff, add a test
   account as MAINTENANCE and another as WORKER. Home, Workers and their
   trades: give the worker Plumbing.
2. As a resident of A-101: Helpdesk, New complaint, "Kitchen tap leaking,
   pipe below the sink is wet", add a photo, send. Without a Gemini key the
   keyword fallback should pick Plumbing.
3. As maintenance: Queue, open it, Assign worker (the plumber is suggested).
4. As the worker: My jobs, Start work, Mark as fixed with a camera photo.
5. As the resident: open it, Fixed, close complaint, give 4 stars.
6. File another one with "please help": it waits as Needs category; pick
   Other from the queue.

## Not in this section

- Worker check-in/out and the live "inside the society" board (Section 5).
- Video, push notifications and charges for work inside a flat (open decisions).
