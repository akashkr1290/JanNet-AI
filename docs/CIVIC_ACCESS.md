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

- The passcode opens Civic for one account and stays open for it on every device.
- A new passcode closes it again for everyone who used the old one. A phone that already had it open
  follows at the second start after that, because the answer is kept on the phone for use without internet.
- 5 wrong tries: that account waits 15 minutes.
- The server keeps only a bcrypt hash of the passcode, in `settings`. No migration.

It decides what the app and the website show. It does not close the complaint API, and app versions
before this change still show Civic.

| Endpoint | Who |
|---|---|
| `GET /api/v1/users/me/civic-access` | Any signed-in person |
| `POST /api/v1/users/me/civic-access` `{passcode}` | Any signed-in person |
| `GET`, `PUT /api/v1/admin/civic-access` `{openForEveryone, newPasscode}` | Admin, Super Admin |
