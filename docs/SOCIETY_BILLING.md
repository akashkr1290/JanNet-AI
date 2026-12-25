# JanNet Society: Accounting and Billing

Maintenance bills, payments, expenses and the ledger of one society. The money never passes through
NagrikConnect: residents pay the society's own UPI ID (or cash, cheque, bank transfer) and the Society
Admin confirms that it arrived.

## Flow

```
Society Admin: Create bills  -> DRAFT (only the admin sees it, amounts can still change)
Society Admin: Send bills    -> DUE   (owners and tenants are told; pay-by day and penalty rule are fixed)
Resident: pays by UPI, enters the 12-digit UTR number -> CHECK
Society Admin: finds the money in the bank account    -> PAID (receipt R-000001 as PDF)
               the money did not arrive (reason)      -> DUE again
Society Admin: enters cash, cheque, bank transfer or UPI directly -> PAID
Society Admin: wrong bill (reason) -> CANCELLED, a new one can be made
```

## Rules

- Amounts are whole rupees; days are Indian days.
- One bill per unit and month, for every active unit. A unit can have its own monthly amount; 0 in the
  settings and no own amount means no bill.
- "Create bills every month" makes drafts once a month from the chosen day on and tells the Society
  Admin. Nothing is sent by itself.
- Late means: not paid after the pay-by day. The penalty starts after the extra days and counts every
  started month, a fixed amount or a percent of the bill (at most 5% a month). It never grows above the
  bill. The society must use the rate it has approved.
- The rule is copied into the bill when it is sent. Changing the settings never changes a sent bill.
- A payment covers the whole bill with the penalty of the day it was paid. Part payments and one UTR
  number for two bills are not supported.
- A UTR number works once in a society, except when its payment was refused.
- Reminders: one unit, or all late units of a month, each at most once in 24 hours.
- Changing the UPI ID is written to the audit log and told to the other Society Admins.
- A unit with an unpaid bill cannot be deleted. Paid bills stay for the accounts.

## Who sees what

| Person | Sees |
| --- | --- |
| Owner, tenant, family | Bills of their own unit, receipts, the ledger |
| Society Admin | All bills, payments to check, expenses with the photo of the bill |
| Guard, worker, maintenance team | Nothing of this |

The ledger shows money in, money out, what is left, the expenses, and how many bills of the month are
paid, never which unit has not paid. A UTR number is shown only to the person who entered it and the
Society Admin. The photo of an expense is only for the Society Admin.

## API (society token, `/api/v1/society/billing`)

| Method and path | Who | Purpose |
| --- | --- | --- |
| `GET /bills/mine` | Resident | Bills of my units, with the UPI ID and a `upi://` link while open |
| `POST /bills/{id}/pay` `{"utr","paidOn"}` | Resident of the unit | I have paid |
| `POST /bills/{id}/receipt` | Resident of the unit, Society Admin | Link to the PDF, works 10 minutes |
| `GET /ledger?period=2026-12`, `POST /ledger/pdf?period=` | Resident, Society Admin | Ledger of a month |
| `GET`, `PUT /settings` | Society Admin | Amount, days, automatic drafts, penalty, UPI ID |
| `GET /bills?period=` | Society Admin | All bills and totals of a month |
| `POST /drafts`, `/drafts/delete`, `/drafts/send` `{"period","dueOn"}` | Society Admin | Make, delete, send |
| `PUT /bills/{id}/amount` `{"amount","everyMonth"}` | Society Admin | Change a draft |
| `POST /bills/{id}/remind`, `POST /remind` `{"period"}` | Society Admin | Remind |
| `POST /bills/{id}/cancel`, `/remove-penalty` `{"reason"}` | Society Admin | Correct |
| `POST /bills/{id}/payments` `{"method","reference","paidOn"}` | Society Admin | Enter money that arrived |
| `GET /payments`, `POST /payments/{id}/confirm`, `/refuse` `{"reason"}` | Society Admin | Check UTR numbers |
| `POST /expenses` (multipart: title, amount, spentOn, photo), `/expenses/{id}/remove`, `/photo` | Society Admin | Expenses |
| `GET /api/v1/public/society-files/{token}` | Holder of the link | The PDF |

## Data

Society migration `V7__billing.sql`: `billing_settings` (one row), `billing_unit_amounts`, `bills`,
`bill_payments`, `society_expenses`. Bills, payments and expenses are kept as long as the society's
database; they hold user ids, no names. PDFs are made when asked for and not stored. Their font has
only Latin letters: a title typed in Hindi is replaced by "Expense (name in the app)".

## Not included

A payment gateway (automatic confirmation needs the society's own gateway account and costs a fee per
payment), part payments, income other than maintenance, GST invoices.
