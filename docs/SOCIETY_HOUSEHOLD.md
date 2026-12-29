# JanNet Society: people of a flat

A flat can have two households: the owner's (owner, co-owner, their family) and the tenant's (tenant,
their family). The rules are in `HouseholdRules`, `GateAccess` and `HouseholdMoves` (backend, `society/`).

## Who may do what

| | Owner | Co-owner | Tenant | Family |
| --- | --- | --- | --- | --- |
| Answer the gate, make entry codes, daily help, vehicles, gate pass | household that runs the flat | same | same | same, can be switched off |
| Pay bills | yes | yes | yes, the owner can switch it off | off until allowed |
| See bills, receipts and the ledger; helpdesk, community board, SOS | yes | yes | yes | yes |
| Invite a co-owner (the Society Admin confirms) | yes | no | no | no |
| Invite, approve, remove a tenant; last day of the agreement | yes | yes | no | no |
| Invite, approve, remove family and set their rights | own | own | own | no |
| Say who lives here (runs the flat) | yes | yes | no | no |
| See the activity of a rented flat, without changing it | yes | yes | no | no |

Only the Society Admin removes an owner or a co-owner.

## Who runs the flat

"Who lives here?" on My flat (owner and co-owner) decides which household runs the flat: visitors,
entry codes, daily help, gate passes and vehicles.

- **Owner**: the owner's household. A tenant of such a flat keeps bills, helpdesk, community and SOS.
- **Tenant**: the tenant's household. The owner and co-owner see the activity (visitors with vehicle
  number, times and who decided; daily help; vehicles; up to 30 days) and can change nothing. They
  also see repairs inside the flat (`SOCIETY_RESIDENT_TOOLS.md`). They do
  not get photos and phone numbers of visitors or gate codes. The owner's family does not see it.
  The tenant is told this on the invitation page and on My flat.

When a tenant joins, the flat switches to Tenant by itself. Without a tenant, choosing Tenant opens
"Add a person".

- Everybody sees visitors only from the day they moved in (`home_since`), never those of the people
  who lived there before.
- A tenant leaves when somebody removes them or after the last day of the agreement (`StayEndJob`,
  every 15 minutes, Indian date). Their family leaves with the last tenant. Their entry codes, gate
  passes, open invitations, vehicles and daily help of this flat are removed, and the gate asks the
  owner again. When a single family member is removed, only their codes and invitations end.

## Rating and gate pass of daily help

Residents of a flat where the person works give 1 to 5 stars; everyone there sees the average and the
number of ratings, never the names. A gate pass says what the person may take out on one day (today to
7 days ahead). The guard sees today's passes; marking the person out uses them up.

## API (society token)

| Method and path | Who |
| --- | --- |
| `GET /api/v1/society/household` | Residents: my flats, people, rights, open invitations |
| `GET /api/v1/society/household/{unitId}/activity?days=7` | Owner, co-owner of a rented flat |
| `PUT /api/v1/society/household/{unitId}/rented-out` `{"rentedOut"}` | Owner, co-owner |
| `PUT /api/v1/society/household/members/{id}/rights` `{"admit","makeCodes","manageHelp","pay"}` | Who manages the person; for a tenant only `pay` changes |
| `PUT /api/v1/society/household/members/{id}/stay` `{"stayUntil"}` | Owner, co-owner; null = no end |
| `POST /api/v1/society/household/invitations` `{"unitId","role","mobileNumber","stayUntil"}` | See the table; at most 20 a day |
| `POST /api/v1/society/household/invitations/{id}/cancel` | Same |
| `POST /api/v1/society/members/{id}/approve`, `reject`, `remove` | Society Admin, or who manages the person |
| `PUT /api/v1/society/daily-help/{id}/rating` `{"stars"}` | Residents of a linked flat |
| `POST /api/v1/society/daily-help/{id}/flats/{unitId}/passes` `{"items","validOn"}` | Residents with the daily help right |
| `POST /api/v1/society/daily-help/passes/{id}/cancel` | Same |

The link and its rules are the same as for staff invitations (`SOCIETY_ONBOARDING.md`).

## Database

- Platform `V44__household.sql`: role CO_OWNER; `family_of`, `lives_here`, `home_since`, `stay_until`
  and the four `may_...` columns on `society_memberships`; flat columns on `society_invitations`.
  Existing family members count as the owner's family with paying switched off. Existing flats with a
  tenant count as rented out.
- Society `V8__ratings_and_gate_passes.sql`: `helper_ratings`, `gate_passes`.
