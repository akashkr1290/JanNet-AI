# JanNet Society: the Society Admin's home, people and facilities

Society migration `V11__facilities.sql`. Bills: `SOCIETY_BILLING.md`. Guards: `SOCIETY_GUARD.md`.

Tabs of a Society Admin: Home, People, Money, Repairs, All tools (and My flat for an admin who lives there).

## Home

"Needs you today" shows only what waits: open SOS, repairs past the time limit, join requests, payments to
check, bookings, moving, reports from the gate, posts, and the removal of an admin. Below: the newest month
whose bills were sent, and how many visitors, daily helpers, guards and workers are inside. "Received" counts
confirmed payments with their late penalty; "still due" is without penalties.

## People and flats

Every active flat with its people, vehicles and unpaid bills, searched by flat, name or vehicle number. The
page of one flat shows mobile numbers to call; the list does not contain them.

## Facilities

| Rule | Meaning |
| --- | --- |
| Booking needed | off: open to everybody, only hours, rules and photo are shown |
| Places | how many flats can have the same time, for guest parking |
| I approve every booking | the booking waits and holds the time; a refusal needs a reason, the flat is told |
| Bookings a month | of one flat; waiting ones count, cancelled and refused ones do not |
| Not for flats with late bills | a sent bill that was due before today and is not paid |
| Closed days | bookings on these days are cancelled and the people told why |

- A flat has at most 3 coming bookings of one facility.
- Price and deposit are only shown. They are paid to the society and are not in the ledger yet.
- Changing hours or price does not change bookings that exist.

## Society Admins

- Another Society Admin is removed only when a second admin says yes within 7 days. The person and all admins
  are told. Asking twice is not a second yes.
- With only two admins the MyNivjan team does it: Super Admin, Societies, Admins.
- Every admin is told when somebody becomes Society Admin.
- Approving, rejecting and removing members and adding staff are in the society's audit log.

## API

| Method and path | Who |
| --- | --- |
| `GET /api/v1/society/admin/today`, `/flats`, `/flats/{unitId}` | Society Admin |
| `POST /api/v1/society/amenities`, `PUT`, `DELETE .../{id}` | Society Admin |
| `POST /api/v1/society/amenities/{id}/photo` (multipart `photo`) | Society Admin |
| `POST /api/v1/society/amenities/{id}/closures`, `DELETE .../closures/{closureId}` | Society Admin |
| `POST /api/v1/society/amenities/bookings/{id}/decide` `{"approve","note"}` | Society Admin |
| `POST /api/v1/society/members/{id}/remove`, `/keep` | Society Admin |
| `GET`, `DELETE /api/v1/admin/societies/{id}/admins[/{membershipId}]` | Super Admin |
