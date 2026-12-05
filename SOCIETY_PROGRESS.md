# JanNet Society: progress

Design: "JanNet Society: system design" (team design document).
Say "CONTINUE" to resume from the first unchecked item.

## Sections

| # | Section | Status |
| --- | --- | --- |
| 1 | Foundation: per-society database and user, society router, society token, isolation tests | Patches ready (10 commits) |
| 2 | Society onboarding: blocks/units generator and CSV, join request and approval, Public/Society picker (Figma UI) | Not started |
| 3 | Helpdesk complaints | Not started |
| 4 | Gate and visitors | Not started |
| 5 | Workers and community | Not started |
| 6 | Oracle Cloud hosting | Not started |
| 7 | Security hardening and pilot launch | Not started |

## Section 1 commits

| # | Commit | Owner | Applied | Tests on laptop |
| --- | --- | --- | --- | --- |
| 01 | db: add societies and society memberships (V39) | Shivangi | [ ] | [ ] |
| 02 | db: add the first society database schema (blocks, units) | Shivangi | [ ] | [ ] |
| 03 | backend: add society settings, database naming and per-society credentials | Akash | [ ] | [ ] |
| 04 | backend: provision a database and MySQL user for each society | Akash | [ ] | [ ] |
| 05 | backend: add society and membership entities for the platform database | Akash | [ ] | [ ] |
| 06 | backend: route society queries to the society's own database | Akash | [ ] | [ ] |
| 07 | backend: society entry token and per-request society context | Akash | [ ] | [ ] |
| 08 | backend: Super Admin creates a society with its own database | Akash | [ ] | [ ] |
| 09 | test: society isolation release gate and access rules | Akash | [ ] | [ ] |
| 10 | docs: society foundation guide and progress file | Akash | [ ] | [ ] |

## Decisions in force (team may change)

- One server; one database and one MySQL user per society.
- Platform database = the existing `jannet_ai` database (accounts already live there).
- Society features use plain JDBC (`SocietyJdbc`), not JPA.
- Pending Sahayak insights patch must be renumbered from V39 to V40 before it is applied.

## Next

Section 2 starts after Section 1 is merged and `SocietyIsolationTest` passes on a laptop and in CI.
