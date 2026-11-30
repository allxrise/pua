# pua: plan

Personal all-in-one Android app. Kotlin + Jetpack Compose, Material 3 Expressive, dynamic (Monet) color.

## Hard constraint: touch dead zone

The phone's right ~22% of the screen (full height) does not register touches. Every screen must work without it.

Rules:
- The whole interactive UI lives inside `TouchSafeRoot` (left part). The dead strip only shows look-only info (`SideRail`: clock now; next reminder or rest timer later).
- Anything that opens its own window must use `SafeDialog` / `SafeAlertDialog`. Don't use `AlertDialog`, `DatePickerDialog`, `TimePickerDialog` or `ModalBottomSheet` directly, because they size themselves to the full screen.
- A control only needs part of itself in the touchable area; its text may extend into the strip. Icon-only controls (top bar actions, nav items) stay fully inside.
- Put controls before labels in rows (switch on the left).
- Swipe gestures must be startable from the left side. Back gesture: left edge only.
- Keyboard keys on the right (Backspace, Enter, P, L…) are unreachable. The editor toolbar provides Enter, Backspace, undo and redo. On the system side, use Gboard's one-handed mode docked left.
- Notification actions: put the most important action first (leftmost).
- Strip width is configurable and has touch calibration (Settings → Touch area). The app is locked to portrait.

## Phases

| # | Phase | Status |
|---|---|---|
| 1 | Foundation: theme, touch-safe zone, navigation shell, settings | ✅ |
| 2 | Basic notes: `.md` vault, list/search, plain editor + keyboard toolbar, autosave/rename | ✅ |
| 3 | Reminders (time): Room DB, one-off + recurring, exact alarms, notification actions, reboot rescheduling | ✅ |
| 4 | Reminders (location): saved places, geofences (Play Services) or `LocationManager` proximity alert as the fallback | ✅ |
| 5 | Gym: exercise library, routines, live session logging, rest timer (countdown notification + exact alarm), PRs/stats | ✅ |
| 6 | Today screen + daily note + inline `@time` / `@place` reminders in notes | ✅ |
| 7 | Habits, expenses/subscriptions, widgets (Glance), Quick Settings tile | ✅ |
| 8 | App-wide: global search (FTS), command palette, encrypted backup, module toggles | ✅ |
| 9 | Complex notes: block-based live-preview editor (own lossless block parser), tables/images/code blocks/callouts, wikilinks | ✅ |
| 10 | Wear OS (rest timer, set logging), Health Connect | ✅ |

## Architecture

- Single `:app` module for now, organized by feature package (`feature/notes`, `feature/settings`, …); split into modules when the build gets slow.
- Manual DI via `PuaApp`.
- Notes: plain `.md` files in `filesDir/vault`; the file name is the title. SAF folder picker for an external/Syncthing vault comes later.
- Structured data (reminders, places, gym, habits, money, inline links, note search index): Room with auto-migrations.
- `:wear` module: Wear OS companion (same applicationId) talking to the phone over the Data Layer.
- Navigation 3 with one back stack; tab roots show the bottom bar.

## Build notes

- JDK 27, Gradle 9.9.3, AGP 9.5.3 (built-in Kotlin), Kotlin 2.4.21, Compose BOM 2026.11.01, compileSdk 37.1, minSdk 31.
- `./gradlew :app:assembleDebug`, `./gradlew :app:testDebugUnitTest`.
- If Google Maven returns 404s for everything, check whether a VPN (e.g. Cloudflare WARP) is on.
