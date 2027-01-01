# "Coming soon" for the Civic side

The Civic side (public problems) can be closed in the app while the Society side is in use.

| | Closed (default) | Open for everyone |
|---|---|---|
| First page, onboarding, sign-in | Not changed: Civic is still described | Not changed |
| After sign-in, tap Civic | "Coming soon" with "Preview" and "About Civic" (the first page of the app) | The civic home |
| Officers, department heads, verification team, administrators | Not changed | Not changed |

**Preview** on the same page goes through every function role by role: citizen, verification team,
officer and maintenance, department head, administrator. The screens are drawn with sample data in
`civic_preview_steps.dart`; real screenshots can replace them later.

**Enter the passcode:** press and hold the icon on the "Coming soon" page; the box appears. The page
does not mention it on purpose.

**Set it:** sign in as an administrator, Setup, tab "Civic side". Set a passcode (at least 6 characters)
or switch "Civic is open for everyone" on. Without a passcode nobody can open the closed Civic side.

- The passcode opens Civic for one account. Going to the Society side, or starting the app again, locks it:
  the next visit needs the passcode again. Without doing that it stays open for at most 12 hours. The lock
  at the top of the Civic side closes it too, on every device. The app starts on the Society side also while it is open this way.
- A new passcode closes it again for everyone who used the old one.
- The app asks the server at every start. Only without internet the last answer counts, for 12 hours.
- 5 wrong tries: that account waits 15 minutes.
- The server keeps only a bcrypt hash of the passcode, in `settings`. `V45__civic_closed_again.sql` closed it once for everybody (30 Dec 2026).

It decides what the app and the website show. It does not close the complaint API, and app versions
before this change still show Civic.

| Endpoint | Who |
|---|---|
| `GET /api/v1/users/me/civic-access` | Any signed-in person |
| `POST /api/v1/users/me/civic-access` `{passcode}` | Any signed-in person |
| `DELETE /api/v1/users/me/civic-access` | Any signed-in person, closes it again |
| `GET`, `PUT /api/v1/admin/civic-access` `{openForEveryone, newPasscode}` | Admin, Super Admin |
