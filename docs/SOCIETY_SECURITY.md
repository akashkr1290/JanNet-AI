# JanNet Society: security and privacy (Section 7)

What protects society data, what is kept and for how long, and what to do
when something goes wrong. Read with docs/SOCIETY_FOUNDATION.md (database
isolation) and docs/ORACLE_CLOUD.md (the server).

## Controls in place

| Area | Control |
| --- | --- |
| Isolation between societies | One MySQL database and one MySQL user per society; the society comes only from the signed society token (claim `sid`), never from the request; every request re-checks an ACTIVE society and an APPROVED membership. `SocietyIsolationTest` is the release gate. |
| Isolation from civic data | On Oracle, society databases run in their own MySQL server (`mysql-society`) with its own root password. |
| Database accounts | Society users have SELECT/INSERT/UPDATE/DELETE on their own tables only, from the Docker network only (`SOCIETY_DB_USER_HOST=172.28.%`). The provisioner account has table rights only on `jn_soc_*`. Passwords are derived (HMAC) from `SOCIETY_DB_CREDENTIAL_SECRET`, never stored. |
| Roles | Every action checks the society role (Society Admin, maintenance, worker, guard, owner, tenant, family) on the server; the app only hides buttons. |
| Audit log | Members approved, rejected or removed, staff added, block list changes, society boundary changes, staff and daily help marked in/out, daily help removed, notices, and every Society Admin moderation (approve, hide, pin, delete) go to `society_audit_log` with who, role, when and what. The Society Admin reads it in the app; rows are only inserted, and deleted after `SOCIETY_RETENTION_DAYS`. |
| Abuse limits | Per person: SOS 5 an hour, visitor codes 30 a day, posts 10 a day, comments 60 a day, daily help 20 a day (HTTP 429); worker location at most once a minute. The general limit of 100 requests a minute per client still applies. |
| Community content | ai-service holds abusive, threatening, spam or ID-number posts for the Society Admin before anyone else sees them. |
| Production start | `ProductionSettingsCheck` refuses to start without a 32+ character `SOCIETY_DB_CREDENTIAL_SECRET` when society features are on, and warns about a root provisioner, `SOCIETY_DB_USER_HOST='%'` and plain-text society database connections to another machine. |
| Transport | Browser to Cloudflare: HTTPS. Worker to server: HTTPS with a public certificate; nginx trusts the caller's IP only with the Worker's key. HSTS and `nosniff` headers. Server ports: 22, 80 (ACME and redirect only), 443. MySQL is not published. |
| Server | Automatic security updates, fail2ban for SSH, key-only SSH login (Oracle default), settings file `chmod 600` owned by root. |
| Secrets in git | `secret-scan.yml` runs gitleaks on every pull request and push to main. |
| Backups | Nightly, AES-256 encrypted, 14 days on the server and 30 days in Object Storage (docs/ORACLE_CLOUD.md). |

## What is kept, and for how long

| Data | Kept | Removed by |
| --- | --- | --- |
| Worker location points | Only on duty and inside the boundary; until the duty ends, at most 24 hours | Duty end, housekeeping |
| Duty (attendance) rows, daily help visits | `SOCIETY_RETENTION_DAYS` (400) | Housekeeping |
| Audit log | `SOCIETY_RETENTION_DAYS` (400) | Housekeeping |
| Gate register, visitor photos, used codes, resolved SOS | 90 days (`SOCIETY_GATE_RETENTION_DAYS`) | Gate sweep |
| Deleted or hidden community posts | 30 days, then removed with comments and votes | Housekeeping |
| Daily help removed from every flat | Name and number stay (for attendance history), the gate code is freed | |
| Number plate photos | Never stored | |
| Proof of the flat (join requests) | Until the request is decided, at most 30 days | `ProofSweepJob`, and at once with the decision |
| Staff invitations (mobile number, role) | 30 days after the 48 hours end; the code only as a SHA-256 hash | `InvitationSweepJob` |
| Bills, payments (UTR number), expenses with photo | As long as the society's database (accounts); user ids, no names | |
| Receipt and ledger PDFs | Not stored; the link works for 10 minutes | `BillingFiles`, in memory |

Residents never see a visitor's mobile number or another flat's daily help
flats. Workers' positions are visible only to the maintenance team and the
Society Admin.

## Incident response

1. **Suspected leak of a secret** (key in a chat, screenshot, commit): change
   it at once. Database passwords: change in `/opt/jannet-ai/config/jannet.env`
   and in MySQL, then `jannet-oracle.sh deploy <current tag>`. A new
   `SOCIETY_DB_CREDENTIAL_SECRET` gives every society user a new password on
   the next backend start. `WORKER_PROXY_KEY`: change on the server and in the
   Worker (`wrangler secret put PROXY_KEY`).
2. **Abuse on the board**: the Society Admin hides the post; repeated abuse:
   remove the member from the society (Members).
3. **A person at the gate who must not enter**: Society Admin adds the mobile
   or vehicle number to the block list; daily help with that number are refused too.
4. **Server compromise or data loss**: create a new server from
   docs/ORACLE_CLOUD.md, restore the last backup (`open-backup`, then the three
   `restore-*` commands), rotate every secret, point the Worker at it.
5. Write down what happened, when, who was affected and what was done; the
   Society Admin informs the affected residents.

## Known limits

- Rate limits are per backend instance (the pilot runs one).
- Location is shared only while the Duty screen is open (no background service).
- The society provisioner can change any MySQL account's password on the
  society MySQL server; treat its password like a root password.
- sslip.io and the free ACME certificate authorities are third parties (as on the AWS pilot).
