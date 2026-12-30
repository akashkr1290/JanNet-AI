# JanNet Society: the guard

Society migration `V10__guard_tools.sql`. Everything here is for guards and the Society Admin.
Visitors, codes, vehicles and the register: `SOCIETY_GATE.md`.

A person who is only a guard starts at the gate and has three tabs: Gate, My shift, My roles. Bills,
ledger and community board are not shown to a guard.

| What | Rules |
| --- | --- |
| Gate desk | note of the guard before, search, six big buttons, waiting, parcels, inside too long, inside, today |
| Several flats | one delivery or service person for up to 5 flats; every flat is asked and answers for itself; marking one row out marks all out |
| Known visitor | 10 digits typed: name and company of the last visit (90 days) are filled in; a blocked number is said at once |
| Search | flat, name, company, mobile or vehicle number; visitors of 30 days and vehicles of residents |
| QR code of a guest | the resident's message has a link to a page with the code as a QR code; it works while the code does |
| Inside too long | delivery and cab 1 hour, service 4 hours, guest 12 hours; residents' vehicles never |
| SOS alarm | red page with the alarm sound and vibration on every tab until a guard answers; the person can be called while the alert is open |
| Handover | who waits, who is inside, parcels and a note; the guard's duty ends; the next guard sees it for 24 hours until read |
| Reports | words, place, one photo; the Society Admin is told and marks it as done; the guard is told |
| Rounds | the Society Admin adds places and prints their QR codes; the first scan starts a round, the last place or 3 hours end it |

- A photo of a printed QR code can be scanned too, so a round does not prove by itself that the guard
  was there.
- Scanning uses the scanner of Google Play services in the Android app (no camera permission). Without
  it the guard types the code; rounds need it.
- The alarm uses the alarm volume. With the app closed the SOS message rings once with the alarm sound
  (channel "sos"), when phone messages are set up (`PHONE_MESSAGES.md`). Some phones hold messages back.
- Handovers, rounds and reports that are done are deleted after 90 days, with the photos.
- The QR codes are made in `QrCode.java` and were read back with OpenCV.

| Method and path | Who |
| --- | --- |
| `POST /api/v1/society/gate/visits` (multipart, `unitId` 1 to 5 times) | Guard desk |
| `GET /api/v1/society/guard/known?phone=`, `/search?text=`, `/shift` | Guard desk |
| `GET`, `POST /api/v1/society/guard/handovers`, `POST .../{id}/seen` | Guard desk |
| `GET`, `POST /api/v1/society/guard/reports` | Guard desk |
| `POST /api/v1/society/guard/reports/{id}/close` | Society Admin |
| `GET /api/v1/society/guard/round-points` | Guard desk |
| `POST`, `DELETE /api/v1/society/guard/round-points`, `POST .../sheet-link` | Society Admin |
| `GET /api/v1/society/guard/rounds`, `/rounds/current`, `POST /rounds/scan`, `/rounds/end` | Guard desk |
| `GET /api/v1/public/visitor-codes/{society}/{code id}` | whoever has the link, while the code works |
| `GET /api/v1/public/society-rounds/{token}` | whoever has the link, 15 minutes |
