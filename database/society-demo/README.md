# Demo society unit lists (fictional)

Test data for JanNet Society onboarding. Both societies are fictional; use
them only on a laptop or a test server, never on the live pilot.

| File | Society | Units |
| --- | --- | --- |
| `demo_greens_units.csv` | Demo Greens (towers and flats) | Tower A and Tower B, 12 floors, 4 flats per floor: 96 flats (A-101 to B-1204) |
| `demo_villas_units.csv` | Demo Villas (villas only, no blocks) | 40 villas (V-1 to V-40) |

Columns: `label,block,type,floor`. `block` and `floor` may be empty; `type` is
FLAT, VILLA, SHOP or OTHER. The Society Admin pastes a file into
"Blocks and flats > Import CSV"; blocks that do not exist yet are created.
