# JanNet Society: foundation (Section 1)

Every society gets its own MySQL database and its own MySQL user. A request
made inside a society can only reach that society's database.

## How it fits together

| Part | Where | What it does |
| --- | --- | --- |
| `societies`, `society_memberships` | Platform database (V39) | Which societies exist, who belongs to which one, in which role |
| `jn_soc_<slug>` | One database per society | Blocks, units and, in later sections, complaints, visitors, workers |
| `database/society-migrations/` | Run in every society database | Schema of a society database (`V1__society_core.sql`) |
| `SocietyProvisioner` | Backend | Creates the database and user (provisioner account), runs the society migrations |
| `SocietyDataSourceRegistry` | Backend | One small connection pool per society, logged in as the society's own user |
| `SocietyContext` | Backend | The society of the current request, set only from a society token |
| `SocietyJdbc` | Backend | Database access for society features (`current()` = current request's society) |

## Request flow

1. The person logs in as today and gets a normal access token.
2. `GET /api/v1/societies/mine` lists their memberships.
3. `POST /api/v1/societies/{societyId}/enter` checks the society is ACTIVE and
   the person has an APPROVED membership, then returns a society token
   (a normal access token plus claim `sid`).
4. On every request with that token, `JwtAuthenticationFilter` repeats the
   check and sets `SocietyContext`. If the check fails, the request is
   unauthenticated (401) and the app enters again.
5. `SocietyJdbc.current()` runs queries in that society's database as that
   society's MySQL user.

The society is never taken from the URL, a header or the request body.

## Who may do what in MySQL

| Account | Rights | Used for |
| --- | --- | --- |
| `DB_USERNAME` (app) | Platform database only | Everything that is not inside a society |
| `jn_soc_<slug>` (one per society) | SELECT, INSERT, UPDATE, DELETE on its own application tables only (granted table by table; not on `flyway_schema_history`) | Requests inside that society |
| Provisioner (`SOCIETY_PROVISIONER_USERNAME`) | Create databases and users, grant, run migrations | Creating a society and rolling out society migrations; never serves requests |

Society users cannot create, change or drop tables, and cannot edit the
migration history. Schema changes only come
from `database/society-migrations/`, run by the provisioner at backend start
(`SocietyMigrationsOnStartup`) and when a society is created.

Society passwords are derived from `SOCIETY_DB_CREDENTIAL_SECRET` (HMAC), so
none is stored. Keep that secret in SSM like `JWT_SECRET`. Changing it locks
the backend out of every existing society database.

## Local setup (laptop, Docker)

Add to `.env` (root is fine on a laptop only):

```bash
SOCIETY_PROVISIONER_USERNAME=root
SOCIETY_PROVISIONER_PASSWORD=<same as MYSQL_ROOT_PASSWORD>
SOCIETY_DB_CREDENTIAL_SECRET=<output of: openssl rand -hex 32>
```

Leave them empty and society features stay off (society endpoints answer 503).

On a server, also set:

- `SOCIETY_DB_USER_HOST`: host part of each society MySQL user, narrowed to the
  Docker network (for example `172.18.%`) instead of `%`.
- `SOCIETY_DB_URL_OPTIONS`: the same TLS options as the platform database URL
  (the pilot overrides `SPRING_DATASOURCE_URL`, so copy its options).

## Production provisioner account

Do not use root on a server. Create a dedicated account once (as root), with a
strong password stored in SSM:

```sql
CREATE USER 'jannet_provisioner'@'%' IDENTIFIED BY '<strong password>';
GRANT CREATE USER ON *.* TO 'jannet_provisioner'@'%';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, DROP, INDEX, REFERENCES
  ON `jn\_soc\_%`.* TO 'jannet_provisioner'@'%' WITH GRANT OPTION;
```

The pattern limits its table rights to society databases. It is still powerful:
with `CREATE USER` it can change the password of any account that lacks
`SYSTEM_USER`, including the platform app user. Treat its password like root's.

## API added in this section

| Method and path | Who | Purpose |
| --- | --- | --- |
| `GET /api/v1/societies/mine` | Any logged-in person | My memberships |
| `POST /api/v1/societies/{societyId}/enter` | Approved member | Get a society token |
| `GET /api/v1/societies/current` | Society token | Which society this request runs in |
| `GET /api/v1/admin/societies` | Super Admin | List societies |
| `POST /api/v1/admin/societies` | Super Admin | Create a society (row, database, user, schema) |
| `POST /api/v1/admin/societies/{societyId}/provision` | Super Admin | Retry a failed creation |
| `POST /api/v1/admin/societies/{societyId}/admins` | Super Admin | Name a Society Admin (`{"userId": 12}`) |

## Limits to know

- `SocietyContext` lives on the request thread. Async or streaming society
  endpoints (added later) must pass the society along explicitly.
- A new society refuses a leftover database with the same code. "Retry" on a
  society that failed half-way finishes it, so only retry your own failures.

## Tests

- `SocietyIsolationTest` (release gate): real MySQL; one society cannot read
  another's data, cannot read the platform database, cannot change the schema.
  Skipped when `SOCIETY_PROVISIONER_USERNAME` is not set; CI sets it.
- `SocietyAccessServiceTest`, `JwtAuthenticationFilterSocietyTest`,
  `JwtServiceSocietyTokenTest`, `SocietyNamesTest`, `SocietyCredentialsTest`.
