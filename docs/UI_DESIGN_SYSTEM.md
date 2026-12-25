# NagrikConnect: Flutter UI design system

This describes the Flutter UI redesign (patch `jannet-ai-complete-ui-redesign.patch`).
It restyles every existing screen to match the reference designs in `UI Photo.zip`.
The functional behaviour did not change. No screens were added or removed, and there
are no new endpoints or new dependencies.

## 1. Where things live

| File | Purpose |
|---|---|
| `lib/core/theme/jan_tokens.dart` | Design tokens: `JanPalette` (light and dark), `JanColors`, `JanSpace`, `JanRadius`, `JanShadows`, `JanBreakpoints` |
| `web/first_page/` | 3D first page of the website (HTML); its colours in `first_page.css` must match `jan_tokens.dart` |
| `lib/core/theme/theme_store.dart` | `ThemeStore`: the light/dark choice on this device |
| `lib/core/theme/jan_theme.dart` | `JanTheme.current({highContrast})` builds the full Material 3 `ThemeData` from the tokens |
| `lib/core/widgets/jan_logo.dart` | Vector logo mark (`JanLogoMark`) and wordmark (`JanLogo`), with no image assets |
| `lib/core/widgets/jan_illustrations.dart` | Skyline / civic-network painters, dashboard hero, state illustrations |
| `lib/core/widgets/jan_surfaces.dart` | `JanBackdrop`, `ResponsiveCenter`, `JanCard`, `JanSectionHeader`, `JanPageHeading`, `JanFieldLabel`, `JanPage` |
| `lib/core/widgets/jan_states.dart` | `JanLoadingView`, `JanSkeletonList`, `JanEmptyState`, `JanErrorState(.fromError)`, `JanBanner`, `showJanSuccessDialog` |
| `lib/core/widgets/jan_stat_card.dart` | `JanStatCard` (tones navy/amber/blue/teal/slate/light) and `JanStatGrid` |
| `lib/core/widgets/jan_shell.dart` | `JanShell`, the adaptive role home shell used by all five roles |
| `lib/core/widgets/jan_form_widgets.dart` | `JanOtpInput` (segmented OTP on one real TextField), `JanPasswordStrength` |
| `lib/features/auth/widgets/auth_layout.dart` | `JanAuthLayout` / `JanAuthHeader` / `JanButtonSpinner` for all auth screens |
| `lib/features/complaints/widgets/status_badge.dart` | `StatusBadge` + `StatusVisual` (colour + icon + label per status) |
| `lib/features/complaints/widgets/category_visuals.dart` | `CategoryVisual` / `CategoryTile` per complaint category |
| `lib/features/complaints/widgets/status_timeline.dart` | `StatusTimeline`, shared by the citizen and officer detail screens |

## 2. Colour and themes

There are two themes. **Light is light blue, dark is green.** The person picks "Same as device",
"Light" or "Dark" in Settings > Theme, or with the sun/moon button on the first page and on the
sign-in screens. The choice is kept on the device (`ThemeStore`).

`JanPalette.light` and `JanPalette.dark` hold the colours. `JanColors.<name>` reads the palette in
use, so it is **not a constant**: do not put it in a `const` expression, a `static const` or a
default parameter value.

| Meaning | Name | Light | Dark |
|---|---|---|---|
| Main colour: buttons, links, selection | `primary` (text on it: `onPrimary`) | `#0F4FD8` | `#2FD6C4` |
| Page | `background` | `#EAF1FF` | `#0D1B20` |
| Cards | `card`, `surface` | `#FFFFFF`, `#F8FBFF` | see `jan_tokens.dart` |
| Headings / text / small text | `navy` / `ink` / `muted` | `#0B1B3F` / `#0B1B3F` / `#475A82` | see `jan_tokens.dart` |
| Panels that are dark in both themes | `contrast` (text on it: `white`) | `#0A2A7A` | `#0B3F3B` |
| Highlight | `hot` | `#FFA81F` | `#FFB23E` |
| Done | `teal` on `tealLight` | `#17693F` | `#8FE08A` |

Every text and background pair used for text is at least 4.5:1 in both themes
(`test/core/theme/theme_test.dart`). The high-contrast setting works on top of both themes.

A custom painter keeps `final JanPalette _palette = JanColors.palette;` and compares it in
`shouldRepaint`, otherwise it keeps the old colours after a switch.

### Complaint status colours

Every status has a colour, an icon and a text label. The label is always shown, so
colour is never the only signal.

- Submitted / Under review: amber
- Verified / Assigned: dark blue (light theme)
- In progress / Reopened: blue
- Resolved / Closed: teal
- Rejected / Duplicate: red
- Escalated: orange-brown

## 3. Responsive rules

- **Breakpoints** (`JanBreakpoints`):
  - Medium is at 720 px.
  - Expanded is at 1024 px.
  - Content is capped at 1180 px and forms at 560 px.
- **Home shells** (`JanShell`):
  - Phones and tablets get the NagrikConnect top bar and a floating rounded bottom navigation.
  - At 1024 px and wider there is a navy side rail (logo, role, destinations, sign out), a slim top bar, and centred content.
- **Auth screens**:
  - Phones get a single column form.
  - At 1024 px and wider, a navy brand panel ("Report. Track. Improve." plus the three onboarding points) sits beside the form.
- **Wide layouts at 860–900 px and up**:
  - These screens switch to two columns: dashboards, submit, detail, verification review, officer detail, department performance and government dashboard.
  - Complaint lists and queues switch to a grid.
  - Grids with fixed-height cards are only used when the text scale is 1.3 or less. Larger accessibility text falls back to lists, so text is never clipped.

## 4. Accessibility

- Every icon button has a tooltip. Images have either a semantic label or `excludeFromSemantics`. Decorative painters sit inside `ExcludeSemantics`. This is enforced by `tool/check_accessibility.py`, which finds 0 violations.
- Cards, stat cards, timeline steps and ward cards are read as one phrase each, for example "Pending: 8" or "In Progress, current status".
- Error text (`ErrorText`) is a live region that begins with "Error:".
- On mobile, touch targets keep Material's padded tap-target size (a 48 dp hit area). Filled buttons are at least 50 dp high.
- User text scaling is never overridden.

## 5. Rules for new UI code

- Use the tokens (`JanColors`, `JanSpace`, `JanRadius`). Do not use raw `Colors.*` or magic numbers.
- Use `withValues(alpha:)`, not `withOpacity`.
- On `DropdownButtonFormField`, use `initialValue`, not `value`.
- Use the shared loading, empty and error widgets instead of a bare `CircularProgressIndicator` or `Text(error)`.
- Never put `JanEmptyState` or `JanErrorState` inside another scroll view. Return them directly: they are already scrollable, so pull-to-refresh keeps working.
