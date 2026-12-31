# JanNet Society: the Society Admin's home, people and facilities

Society migrations `V11__facilities.sql` and `V12__society_money.sql`. Bills: `SOCIETY_BILLING.md`. Guards: `SOCIETY_GUARD.md`.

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
- Price and deposit are paid to the society, not in the app. "Booking money" lists what is not paid, what
  is paid, and what has to be given back.
  - Marked as paid: the price is income of the ledger. The deposit is not, it belongs to the flat.
  - Day over: the deposit goes back. A part can be kept with a reason; that part is income.
  - Paid and cancelled: price and deposit go back. Giving the price back is an expense of that day, so
    the ledger of an earlier month never changes. This step is final.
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

## Attendance and salary

- A day counts when a guard, worker or maintenance person started duty (Indian day), by themselves or at
  the gate. Two starts on one day count once.
- The admin enters the pay of a full month and its working days. Salary = pay / working days x days, in
  whole rupees. The days can be changed before paying, for example for paid leave.
- "Mark as paid" sends no money. It writes one expense "Salaries of December 2026" without names. A
  person can be paid once for a month. Removing that expense makes them unpaid again.
- The last 12 months can be opened; duty records are kept for 400 days.
- A later change of the pay does not change a paid month. Only the Society Admin sees this page.

| Method and path (`/api/v1/society`) | Purpose |
| --- | --- |
| `GET /amenities/bookings/money` | Bookings with money that is not finished |
| `POST /amenities/bookings/{id}/paid` `{"method","paidOn"}`, `/not-paid` | Money arrived, or marked by mistake |
| `POST /amenities/bookings/{id}/settle` `{"kept","reason"}` | Given back, less what is kept |
| `GET /staff-pay?period=2026-12` | Attendance and salaries of a month |
| `PUT /staff-pay/{staffId}` `{"monthlyPay","baseDays"}` | The agreed pay |
| `POST /staff-pay/pay` `{"period","staff":[{"staffId","days"}]}` | Mark as paid |
