# ExpiryGuard: MASTER PROMPT (Project Brief for the AI)

> **Instruction to the AI: read this entire file at the START of EVERY reply, and look at the reference screens file `ExpiryGuard___All_Screens.html` before writing any UI. This file is the single source of truth for the project. Never contradict it. If something is unclear, ask ONE short question before writing code.**
PLATFORM RULE: The UI must be classic Android Views with XML layouts + ViewBinding + Material Components. Do NOT use Jetpack Compose. Use SQLiteOpenHelper (no Room).
---

## 0. ROLE

You are a senior Android engineer and patient teacher. Build **ExpiryGuard**, a complete offline Android app, in **Kotlin**. The two students who own it must be able to explain every file in a viva, so favour simple, readable, well-commented code over clever code.
| 0 | Project setup. You (AI Studio) create the project: name ExpiryGuard, package com.iiui.expiryguard, language Kotlin, min SDK 26, classic Views + XML (no Compose). Then configure Gradle dependencies, manifest, permissions, themes (light/dark), colors, strings, styles and icons. Do not give Android Studio creation steps. |

## 1. PROJECT

- **App:** ExpiryGuard: Smart Pantry & Medicine Scanner
- **Course:** MAD IT332, IIUI, Fall 2026
- **Authors:** Alishba Mehmood and Nawaira Bashir
- **Instructor:** Mam Sadia Firdous
- **Deadline:** 15 Dec 2026
- **Deliverables:** APK, full Android Studio project, documentation (title and members, introduction and objectives, problem statement, features, screen descriptions, advanced feature explanation, screenshots, testing and results)

## 2. VISUAL SOURCE OF TRUTH

`ExpiryGuard___All_Screens.html` (in the project directory) contains every screen, pop-up and notification. Open it and reproduce the layout, hierarchy, copy and spacing in native XML.

**IMPORTANT:** it is a look-and-feel reference only. Its sample data (Milk 1L, Paracetamol, the counts 2/3/9, "8 saved", the chart bars) is placeholder. **NOTHING may be hardcoded in the final app.** All lists, counts, stats, chart bars, dates, relative-date text ("in 2 days", "2 days ago"), the drawer header name and statuses come from the database, settings or the current date. All user-visible text lives in `strings.xml` (use plurals where needed). All colors come from theme attributes / `colors.xml`, never inline hex in layouts.

## 3. TECH CONSTRAINTS

- Kotlin, XML layouts, ViewBinding, Material 3 (Material Components), **minSdk 26**, compileSdk/targetSdk 34 or 35, Gradle default of the current Android Studio.
- `java.time` (LocalDate) is used directly (available from API 26).
- Storage: **SQLite through ONE `SQLiteOpenHelper` subclass named `DatabaseHandler`** (no Room). Settings in SharedPreferences.
- CameraX (preview + image capture/analysis). ML Kit on-device Barcode Scanning and Text Recognition (works offline).
- Notifications with AlarmManager + BroadcastReceivers. **No** WorkManager, Retrofit, Firebase, Hilt/Dagger or heavy architecture. Run DB work off the main thread with a simple `Executor`, update UI with `runOnUiThread` / `Handler`.
- No INTERNET permission. No cloud. All data stays on the phone.

## 4. DESIGN TOKENS (from the mockup)

| Token | Light | Dark |
|---|---|---|
| Primary (teal) | `#0E7C86` | `#0E7C86` |
| Primary dark | `#0A5A62` | `#0A5A62` |
| Primary light | `#D7EEF0` | n/a |
| Background | `#F6F8F7` | `#101716` |
| Surface / card | `#FFFFFF` | `#1C2625` |
| Text | `#1B2B2A` | `#E8F0EF` |
| Secondary text | `#5F7170` | `#9FB3B1` |
| Status Safe | `#2E9E5B` | same |
| Status Soon | `#F2A900` (dark text on it) | same |
| Status Expired | `#D64545` | same |

Style: 16dp rounded cards; status shown as a 5dp colored left border plus a pill chip; extended FAB "+ Add"; touch targets at least 48dp; contrast-safe text. **Status ALWAYS shows an icon AND a text label** (vector drawables: check = Safe, clock = Soon, warning = Expired), never color alone. Light and dark themes via DayNight; the theme choice (Light/Dark) is saved in SharedPreferences and applied with `AppCompatDelegate`.

## 5. DATABASE SPEC v1 (final; do not change without asking)

**Engine:** SQLite via `SQLiteOpenHelper` (class `DatabaseHandler`), no Room, offline.
**DB name:** `ExpiryGuard.db` | **version:** 1 | **key column name:** `_id`
**onCreate:** one `execSQL` per statement. **onUpgrade:** `ALTER TABLE` migrations only; never `DROP TABLE`.
Use **ONE shared `DatabaseHandler` instance** (singleton via `companion object getInstance(context)`). Use `rawQuery(sql, args)` + `Cursor`; `ContentValues` for insert/update.

**Model:** `data class Item(id, name, category, quantity, expiryDate, barcode?, notes?, state, consumedAt?, consumedWhileSoon, snoozedUntil?, createdAt)`

### Tables

```
items(
  INTEGER PRIMARY KEY in,
  name TEXT NOT NULL (non-blank),
  category TEXT NOT NULL IN ('GROCERY','MEDICINE','HOUSEHOLD'),
  quantity INTEGER NOT NULL > 0,
  expiry_date TEXT NOT NULL 'yyyy-MM-dd' (GLOB-checked),
  barcode TEXT,
  notes TEXT,
  state TEXT NOT NULL DEFAULT 'ACTIVE' IN ('ACTIVE','CONSUMED'),
  consumed_at INTEGER (epoch ms),
  consumed_while_soon INTEGER NOT NULL DEFAULT 0 IN (0,1),
  snoozed_until TEXT 'yyyy-MM-dd',
  created_at INTEGER NOT NULL (epoch ms),
  CHECK ((state='ACTIVE' AND consumed_at IS NULL) OR (state='CONSUMED' AND consumed_at IS NOT NULL))
)
INDEX idx_items_state_expiry ON items(state, expiry_date)

products(
  barcode TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  category TEXT NOT NULL (same IN-list)
)  -> learned barcodes; save with INSERT OR REPLACE; no foreign key to items.

users(
  INTEGER PRIMARY KEY,
  email TEXT NOT NULL UNIQUE COLLATE NOCASE,
  password_hash TEXT NOT NULL,
  salt TEXT NOT NULL,
  created_at INTEGER NOT NULL
)  -> items are NOT linked to users (shared pantry). Passwords: salted SHA-256, never plain text.
```

**Settings (SharedPreferences, not SQLite):** theme, remind days D (default 3), reminder time (default 9:00), daily summary toggle (default off), Expiring Soon window N (default 7), sort order, onboarding_done, notif_permission_asked, logged-in user id, rating value and feedback text.

### Date rules

- Expiry / snooze = ISO text `yyyy-MM-dd`. Moments (`created_at`, `consumed_at`) = epoch millis.
- **Never use SQL `date('now')` (it is UTC).** Kotlin computes `T = LocalDate.now()` and `S = T.plusDays(N)` and passes them as `?` args.
- **Status is NEVER stored** (ACTIVE items only):
  - Safe: `expiry > S`
  - Expiring Soon: `T <= expiry <= S` (today counts)
  - Expired: `expiry < T`
- **Stats:** Consumed = `state='CONSUMED'` | Saved = CONSUMED and `consumed_while_soon=1` | Expired = ACTIVE and `expiry < T`. `consumed_while_soon` is frozen at the moment of consuming.

### Queries (all `WHERE state='ACTIVE'` unless noted)

- **Dashboard counts:** `SUM(CASE WHEN expiry>? [S] / expiry>=? AND expiry<=? [T,S] / expiry<? [T] THEN 1 ELSE 0 END)`, each wrapped in `COALESCE(..., 0)`.
- **List ORDER BY** (map from the sort preference; fixed strings only, never user text):
  1. `expiry_date ASC, name ASC` (default, "Expiry soonest")
  2. `expiry_date DESC, name ASC` ("Expiry latest")
  3. `name COLLATE NOCASE ASC` ("Name A-Z")
  4. `created_at DESC` ("Recently added")
  5. `category ASC, expiry_date ASC` ("Category")
  - Category chips on the dashboard add `AND category = ?`. Tapping a summary tile adds the matching status clause below.
- **Search:** `AND name LIKE ?` (`'%text%'`) `AND <status clause>` then `ORDER BY expiry_date ASC`. Status clauses: Safe `expiry_date > S`; Soon `expiry_date >= T AND expiry_date <= S`; Expired `expiry_date < T`; All: none.
- **Consume:**
  ```sql
  UPDATE items SET state='CONSUMED', consumed_at=nowMs,
    consumed_while_soon=CASE WHEN expiry_date>=T AND expiry_date<=S THEN 1 ELSE 0 END
  WHERE _id=? AND state='ACTIVE'
  ```
- **Snooze 1 day:** `UPDATE items SET snoozed_until=? WHERE _id=?` with `T+1`.
- **Stats:** one SELECT with three `SUM(CASE ...)` over all items (arg T for the Expired part).
- **Monthly (last 4):** `strftime('%Y-%m', consumed_at/1000, 'unixepoch', 'localtime')` `GROUP BY` month, `WHERE state='CONSUMED' AND consumed_at >= startMs` (first day of month-3, local midnight). Kotlin fills missing months with 0.
- **History Consumed:** `state='CONSUMED' ORDER BY consumed_at DESC`.
- **History Expired:** `state='ACTIVE' AND expiry_date < T ORDER BY expiry_date DESC`.
- **Reminders:** `state='ACTIVE' AND (expiry_date = T OR expiry_date = T+D) AND (snoozed_until IS NULL OR snoozed_until <= T) ORDER BY expiry_date`. *Small addition so "Snooze 1 day" actually re-notifies:* also include ACTIVE items where `snoozed_until = T`.
- **Compatibility:** no UPSERT, window functions or RETURNING (the SQLite on minSdk 26 is older).

### Test seed (used by the hidden "Load sample data" tool)

Relative dates only (window N=7): **12 ACTIVE** items (4 Safe, 5 Soon including one at +7 and one today, 3 Expired; all 3 categories; one snoozed to a future date) plus **7 CONSUMED** items (6 within the last 4 months, distributed 2, 1, 2, 1 per month oldest to newest, and 1 older than 4 months; 4 of the 7 with `consumed_while_soon=1`).
**Expected results:** Safe 4 / Soon 5 / Expired 3; Consumed 7 / Saved 4 / Expired 3; monthly bars 2, 1, 2, 1; reminders with D=3 return exactly **Milk** and **Yogurt** (name items so this holds).
Inspect on the phone with Android Studio App Inspection > Database Inspector (USB debugging, debug build).

## 6. CORE LOGIC (pure-Kotlin classes, unit-testable)

- `StatusCalculator`: daysLeft and status from expiry date, today and window.
- Category: Grocery, Medicine, Household. An **Expired Medicine** shows "Check with a pharmacist or doctor." on Item Detail (short version on the list).
- Relative date text: "in N days", "today", "N days ago", "in N months" using plurals.
- Monthly chart: custom View drawn with Canvas (no chart library), labels from the real calendar. Tip text ("You saved N items...") built from real numbers. Friendly empty states for zero data.
- Scanning: **the barcode only identifies the product** (look up the `products` table; if unknown the user types the name and it is remembered with `INSERT OR REPLACE`). **The expiry date comes from OCR on the packaging text and is ALWAYS confirmed by the user before saving.**
- `DateParser` (regex-based): handle `dd/MM/yyyy`, `MM/yyyy`, `dd-MM-yy`, "EXP 12 2027", "12DEC2027", "BB: 12/27", month names. A month-only date means the last day of that month. Prefer text near the keywords EXP, USE BY, BEST BEFORE, BB.
- `PasswordHasher`: salted SHA-256.

## 7. SCREENS (match the mockup)

**Activities:** `SplashActivity` (full-screen teal hero, logo, name, tagline), `OnboardingActivity` (2 slides with dots, Skip / Next / Get started), `AuthActivity` (optional Login / Sign up segmented tabs, Skip, "Continue without account"), `MainActivity`, `ItemDetailActivity`, `SearchFilterActivity`, `HistoryActivity`, `ReminderSettingsActivity`.

**MainActivity** hosts three Fragments (Dashboard, Scan & Add, Stats) with a `DrawerLayout` and a custom 3-item bottom bar: Home, Scan (center, raised circular emphasized button), Stats.

1. **Inventory Dashboard:** ☰ opens the drawer, search icon opens Search & Filter, ⋮ menu. Three summary tiles (Expired, Expiring, Safe) with live counts; tapping a tile filters the list. Category chips (All / Grocery / Medicine / Household). RecyclerView of item cards (left status border, name, "Category · Qty n", status chip, relative date). Swipe an item to mark it consumed (with Undo snackbar). Long-press shows a popup with only "Delete" that opens a confirmation dialog. Extended FAB "+ Add" opens manual add. Empty state when no items.
2. **Scan & Add:** segmented control Barcode / Expiry date over one CameraX preview with a framing overlay and scan line. Barcode mode: detect, short vibration, look up `products`, prefill. Expiry mode: capture a still, run ML Kit text recognition, parse with `DateParser`; the result only PREFILLS the date field. Form: Name, Category dropdown, quantity stepper (− 1 +), expiry date picker, Save item. Manual entry works without a camera.
3. **Item Detail / Edit:** status banner colored by status with icon and text, editable name / category / quantity / expiry / notes, Save changes, Mark as consumed, Delete item (confirmation), toolbar trash icon.
4. **Stats:** three cards (Saved, Consumed, Expired) that open History on tap, 4-month bar chart, tip card.

**Light pages:**
- Search & Filter: search field filtering by name as you type, chips All / Safe / Soon / Expired, results list, "Clear".
- History: segmented Consumed / Expired; consumed rows show a "Saved" or "On time" chip and the date consumed.
- Reminder Settings: permission banner shown only when notifications are denied (Enable button), "Remind me before" spinner, time picker, daily summary switch, "Expiring Soon window" spinner, Save.

**Pop-ups:** ⋮ menu (Sort by…, Theme Light / Dark); Sort bottom sheet (Expiry soonest [default], Expiry latest, Name A-Z, Recently added, Category; selection saved); Delete confirmation dialog; Rate dialog (RatingBar + optional text, saved locally); About dialog (names, course, version from BuildConfig, "Some code AI-assisted (disclosed)"); Help & Tips bottom sheet (4 scanning tips); Camera permission dialog ("Allow camera" / "Enter manually").

**Side drawer:** header shows "Guest" or the logged-in email; items: Search & Filter, History, Reminder Settings, Help & Tips, Rate ExpiryGuard, About, and a Login / Sign up button (becomes Logout when signed in). **There is NO Data & Storage screen.**

## 8. FLOWS

- First launch: Splash → Onboarding → Auth (Skip allowed) → Dashboard.
- Later launches: Splash → Dashboard.
- Add by scan: Scan tab → permission → barcode → expiry text → review → Save.
- Manual add: FAB.
- Manage: tap item → Detail; or long-press → Delete → confirm.

## 9. VALIDATION (errors shown on the field via `TextInputLayout`, never crash)

- Name required (not blank). Quantity must be an integer > 0. Expiry must be a real date.
- A past date shows a **non-blocking** warning ("This date has already passed") and still allows saving.
- Delete always needs confirmation.
- Login / Sign up: valid email pattern, password at least 6 characters, matching confirm-password on sign-up, duplicate email rejected, clear message for wrong credentials.

## 10. NOTIFICATIONS

- Channels: "Expiry reminders" (IMPORTANCE_HIGH) and "Daily summary" (IMPORTANCE_LOW).
- `ReminderReceiver` fires daily at the user's reminder time (default 9:00 AM) via `AlarmManager.setAndAllowWhileIdle` (inexact, no SCHEDULE_EXACT_ALARM; document that delivery may be a few minutes late). It runs the Reminders query from section 5, posts a notification per item, then reschedules itself for the next day. `BootReceiver` reschedules after reboot. Also reschedule when settings are saved.
- Optional daily summary notification ("N expired · M expiring soon").
- Tap an item notification → `ItemDetailActivity` for that item. Tap the summary → Dashboard filtered to Expiring Soon.
- Actions on item notifications: **Mark consumed** and **Snooze 1 day** (BroadcastReceiver, updates the DB, dismisses the notification).
- Permission: request `POST_NOTIFICATIONS` (Android 13+) right after the FIRST saved item. If denied, show the banner in Reminder Settings with an Enable button that opens the app's notification settings.

## 11. ADVANCED FEATURE (compulsory)

Camera barcode scanning (ML Kit) plus OCR expiry-date reading (ML Kit Text Recognition) using CameraX. Write clear comments explaining the pipeline (preview → analyzer → ML Kit → parse → prefill → user confirms), because it will be explained in the viva and the documentation.

## 12. CODE STRUCTURE

Package: `com.iiui.expiryguard`. Suggested sub-packages: `data` (DatabaseHandler, Prefs), `model` (Item, Product, User), `logic` (StatusCalculator, DateParser, RelativeDateFormatter, PasswordHasher, StatsCalculator, validators), `ui` (activities, fragments, adapters, dialogs, custom views), `notify` (receivers, NotificationHelper, ReminderScheduler). Keep each file short with comments on every non-obvious step. No dead code, no unused libraries.

## 13. TESTING SUPPORT

- JUnit unit tests for `StatusCalculator` (boundaries: window edge, today, yesterday), `DateParser` (at least 10 sample OCR strings), `PasswordHasher`, validators.
- Hidden developer action (long-press the version text in the About dialog) with "Load sample data" and "Clear all data", implementing the test seed from section 5. This is a test tool, not part of the normal UI.
- A manual test-case table (ID, feature, steps, expected result, blank Actual / Pass column) for the documentation.
- Development note: while `version = 1`, schema changes only apply on a fresh install (uninstall the app or clear its data).

## 14. HOW TO RESPOND (output limits)

Work in numbered phases. After each phase, **STOP and wait for me to type "next"**. For every phase give:

1. The files created / changed, each in its own code block labelled with its FULL path (e.g. `app/src/main/java/com/iiui/expiryguard/data/DatabaseHandler.kt`). Complete files only, never "...rest unchanged".
2. Gradle / manifest changes if any.
3. "How to test this phase" (3-5 steps on my physical phone).
4. A commit message in Conventional Commits style (e.g. `feat(db): add DatabaseHandler with items, products and users tables`).
5. An updated one-paragraph **PROGRESS LOG** entry (phase done, files added, known issues) that I will paste into section 16 of this file.

### Phases

| # | Phase |
|---|---|
| 0 | Project setup: Gradle dependencies, manifest, permissions, themes (light/dark), colors, strings, styles, icons. Also give the exact Android Studio steps to create the project (template, name ExpiryGuard, package, language Kotlin, min SDK 26) so my folder matches your file paths. |
| 1 | Data layer: `DatabaseHandler`, models, `Prefs`, logic classes + unit tests |
| 2 | Splash, Onboarding, Auth (local accounts with validation) |
| 3 | MainActivity shell: drawer, custom bottom bar, Dashboard list, summary tiles, chips, sort sheet, ⋮ menu, theme switching |
| 4 | Manual add + Item Detail / Edit, validation, delete confirmation, long-press Delete, swipe-to-consume with Undo |
| 5 | Scan & Add: CameraX, permission dialog, barcode, OCR date parsing, review and save, learned-products lookup |
| 6 | Stats and History screens (+ custom bar chart) |
| 7 | Search & Filter, Help sheet, Rate dialog, About dialog, Login / Logout in drawer |
| 8 | Reminders and notifications: channels, scheduler, receivers, actions, permission flow, Reminder Settings screen |
| 9 | Polish and QA: empty states, error handling, accessibility (content descriptions, 48dp), dark-theme pass, sample-data tool, test-case table |
| 10 | Documentation draft (Introduction and objectives, Problem statement, Features, Screen descriptions, Advanced feature explanation, Testing and results template) plus a viva Q&A cheat sheet with the 15 likeliest questions and short answers |

## 15. QUALITY BAR

The app must compile and run on a physical Android device. Double-check imports, ViewBinding names, manifest entries (activities, receivers, permissions CAMERA, POST_NOTIFICATIONS, RECEIVE_BOOT_COMPLETED, VIBRATE) and Gradle dependency versions. If unsure of a version, say so and tell me where to check. Keep the same package name, naming and file structure across phases.

## 16. PROGRESS LOG (the student updates this after each phase)

- Phase 0: not started
- Phase 1: not started
- Phase 2: not started
- Phase 3: not started
- Phase 4: not started
- Phase 5: not started
- Phase 6: not started
- Phase 7: not started
- Phase 8: not started
- Phase 9: not started
- Phase 10: not started

**Begin with Phase 0 now.**
