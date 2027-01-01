# JanNet Society: the society office

Migration `V46__treasurer_and_committee.sql`, society migration `V13__society_office.sql`.

## Who may do what

| | Society Admin | Treasurer | Committee |
|---|---|---|---|
| Bills, payments, expenses, budget, booking money | yes | yes | reads ledger and budget only |
| Which flat has not paid | yes | yes | no |
| UPI ID, pay of staff, members, gate | yes | no | no |
| Salaries: see and mark as paid | yes | yes | no |
| Machines, committee papers, month report | changes | reads | reads |
| Say yes to a big expense of somebody else | yes | yes | yes |

The roles are added under All tools, Admin team. The person needs an account and keeps the role in the flat.
In the app they get the tab Office. The rule is checked on the server for every request.

## Notices

- For everybody, some flats or blocks, owners, flats with late bills, or the staff. Others cannot read them.
- Now or at a time in the next 90 days; with one PDF or photo (10 MB).
- The app reports when a notice was shown. Only the Society Admin sees "opened by 94 of 120 people", and can
  remind the rest once in 24 hours. Who opened it is not shown to anybody.
- Urgent: the message starts with URGENT and the notice is red. It does not ring like an SOS.

## Machines and services

- Also insurance and licences: everything that is due or ends on a day.
- The Society Admins are reminded 7 days before, once more when the day passed, and 30 days before a contract ends.
- "Service done" sets the next day and can write the cost into the expenses.
- "Not working" tells the flats of the block (or all) and the maintenance team at once. It does not open a repair.

## Documents

PDF or photo, for residents or only for the admin team. Links work for 5 minutes. Guards and workers see none.

## Meetings

- One vote for each flat, by its owner or co-owner, changeable while the voting is open.
- The voting opens once and its end cannot be moved. Before the end nobody sees numbers, also not the Society
  Admin; after it only numbers are shown. The database keeps which flat voted what, so that a flat can change its
  vote; the app never shows it.
- This is a tool for the society, not a check of what the by-laws or the law ask for (notice period, quorum).

## Big expenses

Off at first. Above the limit an expense waits until a second person of the admin team says yes; before that it is
not in the ledger. The person who asked can only take it back. Salaries and booking money are not asked for. The
limit can be set only while there is a second person; everybody in the team is told when it changes.

## Month report

Money, repairs and gate of a month as a page and a PDF without names. CSV tables (bills, payments, income and
expenses) for the Society Admin and the Treasurer, attendance only for the Society Admin. Every table download is in
the audit log.

## API (society token, `/api/v1/society`)

| Method and path | Purpose |
| --- | --- |
| `POST /community/notices` (multipart), `/notices/seen`, `/notices/{id}/remind`, `/notices/{id}/file` | Notices |
| `GET`, `POST /machines`, `PUT`, `DELETE /machines/{id}`, `POST /machines/{id}/service`, `/stop` | Machines |
| `GET`, `POST /documents` (multipart), `POST /documents/{id}/open`, `DELETE /documents/{id}` | Documents |
| `GET`, `POST /meetings`, `PUT /meetings/{id}`, `POST .../cancel`, `.../voting`, `.../coming`, `PUT .../minutes` | Meetings |
| `POST /meetings/{id}/items/{itemId}/vote` `{"unitId","choice"}` | Vote of a flat |
| `GET /reports?period=`, `POST /reports/download?kind=&period=` | Month report |
| `GET /billing/approvals`, `PUT /billing/approvals/limit`, `POST /billing/approvals/{id}` | Big expenses |
