# CLAUDE.md

## Governing document

**SPEC.md in the project root is the source of truth for this project.** Always read and follow it.
Before making any product, architecture, or scope decision, check it against SPEC.md. If a request
conflicts with SPEC.md, say so explicitly before proceeding, and don't silently deviate from it. If
SPEC.md itself needs to change, that's the user's call — ask, don't assume.

Do not implement functionality from a later development phase (SPEC.md section 13) while working on an
earlier one, and don't skip ahead on section 11's "future expansion" items (iOS/KMP, multi-user backend)
— the code should stay ready for them without actually building them now.

## Project

OnTheWay: a native Android app (Kotlin, Jetpack Compose) that scans a Gmail account for shipment
emails, detects tracking numbers, and tracks packages via Ship24/17TRACK. Single user, local-only
storage (Room), Hebrew (RTL) and English UI, by the system language unless chosen in the app. See SPEC.md for full detail.

## Module structure

- `:core:domain` — pure Kotlin, **no Android dependencies, no third-party libraries** (stdlib only).
  Must stay portable to Kotlin Multiplatform. Models, use cases, the `MailSource`/`TrackingProvider`/
  `TrackingNumberDetector`/`CarrierResolver` interfaces, and the tracking-number detection engine live
  here. Never import `android.*` or add a dependency here without checking it's KMP-safe.
- `:core:data` — Android library. Room (`local/`), Gmail REST client + MIME mapping (`gmail/`),
  Credential Manager/AuthorizationClient (`auth/`), domain repository implementations (`repository/`),
  DataStore, EncryptedSharedPreferences. Implements the domain interfaces. Feature modules that need
  real data (not just domain models) depend on this directly — `:feature:onboarding` for sign-in,
  `:feature:packages` for scanning — there's no separate repository-interface-only layer beyond
  what's already in `:core:domain`.
- `:core:ui` — Android library. Shared Compose theme (Material 3, dynamic color, RTL, dark-mode-follows-
  system) and common composables used by feature modules. Not in SPEC.md's module list explicitly, but
  added to avoid duplicating theme code across features; keep it to shared design-system pieces only.
- `:feature:packages`, `:feature:suggestions`, `:feature:details`, `:feature:archive`,
  `:feature:settings`, `:feature:onboarding` — one screen area each, own ViewModel, expose a nav route.
- `:app` — Hilt application class, MainActivity, NavHost wiring all feature routes together.

## Conventions

- All user-facing strings go in `strings.xml`, Hebrew (`values/strings.xml`) as the default locale,
  English as an additional locale — never hardcode UI text in Kotlin.
- Every Room entity includes a `userId` column (SPEC.md section 11), even though there's one user today.
- Never commit API keys, OAuth client secrets, or tokens. `local.properties` and any secrets file stay
  out of version control.
- New dependencies: check the latest **stable** version (no alpha/beta/rc) via the relevant Maven
  metadata before adding, rather than guessing from training data — this project tracks current
  releases, not whatever was current as of the assistant's knowledge cutoff.

## Build

- JDK: use the Android Studio bundled JBR (`C:\Program Files\Android\Android Studio\jbr`) — no other
  JDK is on PATH in this environment. Set `JAVA_HOME` for the shell before invoking `gradlew`.
- Build: `.\gradlew.bat build`
- Unit tests only (fast, no emulator): `.\gradlew.bat :core:domain:test`
- Full test suite: `.\gradlew.bat test`
- AGP 9.x has built-in Kotlin support — do not add the `org.jetbrains.kotlin.android` plugin to any
  Android module; it's incompatible with AGP's new DSL. `:core:domain` is the one module that still
  applies `org.jetbrains.kotlin.jvm` (plain Kotlin, unrelated to AGP's built-in Kotlin).
- Kotlin is pinned to 2.4.21 in `gradle/libs.versions.toml`, not the newest 2.5.x line: Hilt 2.61's
  bundled kotlin-metadata reader only understands metadata up to version 2.4.0, so Kotlin 2.5.0
  output breaks KSP/Hilt annotation processing (`[Hilt] Provided Metadata instance has version
  2.5.0, while maximum supported version is 2.4.0`). Re-check Hilt's own release notes before ever
  bumping Kotlin past 2.4.x.
- `compileSdk = 37` needs `compileSdkMinor = 1` alongside it in every Android module — compose-bom
  2026.12.00's libraries require API 37.1, and AGP now versions feature-drop platforms with a minor
  number (`compileSdkMinor`, AGP DSL since 8.10.1) separately from the major `compileSdk` int.
- AGP is pinned to 9.3.3, not the newest 9.5.x line: this machine's installed Android Studio build
  caps out at "AGP 9.3.0" and refuses to sync anything newer. Used the latest 9.3.x patch rather
  than the bare .0 (Studio's ceiling is a major.minor check, not an exact-version allowlist, and the
  patch releases fix real bugs on this exact Windows+JDK17 setup). Gradle (9.9.4) and Kotlin (2.4.21)
  needed no changes for this — both already clear AGP 9.3.x's own minimums (Gradle ≥9.5.0, KGP
  ≥2.2.10). Re-check Android Studio's own supported-AGP ceiling (Help → About, or the sync error
  message) before ever bumping AGP again.
- `local.properties`'s `sdk.dir` must escape both `\` and the drive-letter `:` for Android Lint's
  `PropertyEscape` check to pass (e.g. `sdk.dir=C\:/Users/you/AppData/Local/Android/Sdk`) — otherwise
  `lintDebug` fails the build even though Gradle itself reads the path fine.
- Google Cloud Console's Web OAuth client ID (`GOOGLE_WEB_CLIENT_ID`, used as Credential Manager's
  `serverClientId`) is read from `local.properties` into a `:core:data` `BuildConfig` field — never
  hardcode it in source. Same pattern as `sdk.dir`: machine/project-specific, kept out of git.
- `GoogleIdTokenCredential.email` (googleid library) is nullable even though it's populated for every
  real Google account in practice — treat a null as a sign-in failure rather than force-unwrapping.

## Installing on the physical device

- The user has two phones, an S26 (SM-S948B, daily use, real data, Gmail and SMS connected) and an S20
  (SM-G980F, for testing). Install every new version on both when both are connected (the script does that
  by itself). Test on the S20; use the S26 only for what needs Gmail or SMS. With both connected, give
  `adb` a `-s <serial>`.
- No need to ask before building and installing on the user's phone — do it whenever a change is
  ready to try, without stopping to confirm first. This replaces the earlier "always ask before
  installing" habit; the rules below are what still make that safe to do unprompted.
- **Every install to the physical device, including quick debug iterations, must go through
  `scripts\install-on-device.ps1`** (optionally `-Description "<desc>"` to name the backup folder)
  - it runs `scripts\backup-device-db.ps1` first and refuses to build/install/launch at all if that
  backup didn't succeed. **Never call `gradlew installDebug`/`:app:installDebug` or `adb install`
  directly** - this replaced an earlier habit (plain `gradlew :app:installDebug` calls during rapid
  iteration) that made it too easy to reinstall without a fresh backup in between.
- Never use a destructive migration (`fallbackToDestructiveMigration`) to get around a schema
  change — every schema change needs a real, explicit `Migration(n, n+1)` added to
  `AppDatabase.ALL_MIGRATIONS`. See "Package merging and product details" and "17TRACK provider"
  below for why.
- Background agents or subagents must never install or run anything on the device — installing is
  reserved for the main assistant session talking directly to the user in real time.
- **Never let a manual on-device test actually register a tracking number with a real provider
  (Ship24/17TRACK).** 17TRACK's quota in particular is a one-time grant that never renews (see
  "Tracking provider / quota conservation" below) - a real registration call burns it permanently,
  it can't be undone by deleting the test package afterward. This happened once: manually adding
  "RS1234567890Y" to test that adding a package triggers an immediate refresh actually spent one
  real 17TRACK unit. When a manual add/refresh flow needs testing on the device, either type a
  tracking number `TestTrackingNumberFilter.looksLikeTestValue` already blocks (an all-repeated-digit
  value, a sequential run like `1234567890`/`0123456789`/`9876543210`, a short repeating pattern
  like `121212121212`, or a numeric payload under 1,000,000) so `RefreshTrackingUseCase` skips
  registration entirely, or mock/stub the provider instead of hitting the real API. Never invent a
  new "obviously fake" shape and assume it's covered - check it against `TestTrackingNumberFilter`
  first (or extend the filter first if it's genuinely a new class of fake value).
- `scripts\backup-device-db.ps1` deliberately does **not** set `$ErrorActionPreference = "Stop"` and
  never checks `$?` after an `adb` call - only `$LASTEXITCODE`, via a local `Invoke-AdbChecked`
  helper. `adb pull`/`adb shell` routinely write their own progress text to stderr even on a clean
  success; PowerShell 5.1 wraps any native-command stderr line as a non-terminating error, and
  `ErrorActionPreference = "Stop"` promotes that into a terminating exception - this is exactly what
  made the script abort after backing up only `ontheway.db` and silently skip `-wal`/`-shm`, forcing
  a manual finish. `$LASTEXITCODE` isn't affected by that stderr-wrapping quirk and is the only
  signal checked now; the whole script body also runs in a `try/catch` that does `exit 1` on any
  failure (missing adb, unknown package, a pulled file that's missing/empty, nothing found on device
  at all) and `exit 0` only once every present file is confirmed pulled and non-empty.

## Gmail quota notes (Phase 3)

- `messages.get` costs **20 quota units** normally but **60** when `format=full/raw/html` - a real
  3x difference, not just a bandwidth saving. Default quota is 6,000 units/user/minute, so
  `format=full` on every message in a large mailbox blows through it fast (850 msgs x 60 = 51,000
  units). This is why scanning fetches cheap metadata stubs first and only pays for a full fetch on
  messages that look tracking-related (`ScanMailboxUseCase.looksWorthFullFetch`) - don't "simplify"
  this back to always fetching full, it's not a stylistic choice.
- `GmailQuotaLimiter` paces every Gmail API call (list/history/get) against a sliding 60s window at
  ~70% of the real limit; `GmailMailSource.withRetry` separately retries 429/403
  `rateLimitExceeded`/`userRateLimitExceeded` with backoff+jitter, honoring `Retry-After`. These are
  complementary, not redundant - the limiter tries to avoid hitting the wall, the retry handles it
  when pacing wasn't enough (e.g. other usage on the same quota).
- Scan progress (which message ids still need a full fetch) is persisted via
  `ScanProgressRepository`/DataStore *before* fetching starts, so an interrupted or rate-limited
  scan resumes without re-deciding or re-fetching anything already done - don't remove this to
  "simplify" the flow, it's what makes a multi-minute scan on a large mailbox survive process death.
- The initial/incremental scan runs inside `ScanMailboxWorker` (WorkManager + Hilt), not directly
  from a ViewModel - this is deliberately minimal WorkManager usage (one-off `OneTimeWorkRequest`
  triggered by "Scan now"), not the full SPEC.md Phase 5 feature (periodic 15-minute scheduling,
  notification channels). Don't expand it into Phase 5's scope without that being asked for
  explicitly.

## Package merging and product details (Phase 3)

- `Package.productName` is nullable and **must stay that way** - never fall back to the sender
  name, the store's display name, or the raw email subject when extraction finds nothing. The UI
  (`PackagesScreen.displayProductName`) is responsible for showing a placeholder; the stored value
  itself should honestly reflect "we don't know this yet" so enrichment can tell the difference.
- `ScanMailboxUseCase.handleFullMessage` checks *all* of an email's high-confidence tracking
  candidates together (`findByTrackingNumber`) before deciding create-vs-link: if any of them
  already belongs to a package, every other candidate from that same email is added to that same
  package and the package is enriched from this email, instead of the old per-candidate
  `continue`-if-exists check that silently dropped a second, richer email once the tracking number
  already existed. This is also what makes a carrier email (Israel Post) and a store email
  (AliExpress) for the same shipment end up as one package rather than two.
- `EnrichPackageDetailsUseCase` runs after every scan (from `ScanMailboxWorker`, failure-tolerant -
  it never fails the worker) and searches the mailbox for any package still missing a product name
  or image, by tracking/order number, wider than the normal 30-day window since the original order
  email can be much older than that. **As of the "don't track shipments over a year old" change
  (user-requested), this search, `BackfillAmazonOrdersUseCase`'s sender search, and
  `BackfillEmailStatusUseCase`'s per-tracking-number search are all bounded to the last
  `RefreshTrackingUseCase.STALE_THRESHOLD_MILLIS` (1 year) via `MailSource.searchMessageIds`/
  `searchMessageIdsFromSenders`'s `sinceEpochMillis` parameter** - this reverses the original
  "deliberately no date bound" design (which existed to find an order email older than the normal
  scan window); don't remove the bound again without the user asking for it back. A one-time
  cleanup (`DeleteOldPackagesUseCase`, run once via `OldPackageCleanup`/`UserPreferences.
  oldPackagesCleanedUp`, gated like `SnippetPrivacyCleanup`/`piiSnippetsCleaned`) deleted every
  package already over a year old at the time this change shipped - it is not a recurring rule and
  nothing calls it again.
- `AppDatabase` uses `fallbackToDestructiveMigration(true)` rather than a real `Migration` - this
  project is pre-release with no shipped schema to preserve yet. Once there's real user data to
  keep across updates, replace this with proper versioned migrations before changing the schema again.
- **Every entity/schema change requires bumping `@Database(version = ...)` in `AppDatabase.kt`,
  not just adding the destructive-migration fallback.** The fallback only covers migrating between
  two different version numbers with no matching `Migration`; it does nothing for a schema change
  left at the *same* version number. That case fails Room's identity-hash check on open with
  `IllegalStateException: Room cannot verify the data integrity... forgot to update the version
  number` - this crashed the app on-device after the `productName` nullability change because the
  version bump was missed. Always bump the version in the same change that edits an `@Entity`.
- A destructive migration wipes Room (`packages`, `tracking_numbers`, `scanned_emails`, ...) but
  **not** the Gmail sync state (`historyId`, scan progress) in DataStore - those are a separate
  persistence layer and survive. Without the `onDestructiveMigration` callback in
  `DatabaseModule.provideAppDatabase` (which clears the `gmail_history_id_*`/`last_sync_at_*`/
  `scan_pending_ids_*`/`scan_total_count_*` keys), the next scan after a schema-version bump would
  run an incremental `history.list` from the old historyId against an empty Room db, find nothing
  new, and return 0 results instead of falling back to a full 30-day scan. Keep this callback in
  sync with any new DataStore keys `ScanMailboxUseCase` depends on for deciding initial-vs-
  incremental scan.

## Auth notes (Phase 3)

- Sign-in (who the user is) and Gmail authorization (access to Gmail data) are two separate,
  deliberately decoupled steps per Google's current guidance: Credential Manager
  (`GoogleSignInManager`) for sign-in, `AuthorizationClient` (`GmailAuthorizationManager`) for the
  `gmail.readonly` scope grant. Don't try to get an access token out of the Credential Manager flow.
- No backend server exists in this phase (SPEC.md section 11), so authorization never requests
  offline access / a server auth code / a refresh token — just a short-lived (~1hr) access token via
  plain `AuthorizationRequest`, re-requested (silently, no UI, as long as the grant hasn't been
  revoked) every time a scan needs one. Don't add `requestOfflineAccess()` until there's an actual
  backend to exchange that code safely.

- Play services caches the access token and returns it even after the user revoked access, so Gmail answers 401 and
  no consent screen shows. Connecting Gmail therefore uses `requestAccess(ignoreCachedToken = true)`, and a token that
  got a 401 is cleared from the cache and requested again once per scan.
- Gmail is optional. `UserPreferences.userId` finds the user's data and never changes once set;
  `signedInEmail` only says whether there is a mailbox to read. Never use one in place of the other.
  Connecting another mailbox clears the scan position, which is stored per `userId`.

## Tracking provider / quota conservation (Phase 4)

- The account is on Ship24's **per-shipment** plan, not per-call - this is a real billing-model
  distinction in Ship24's own API, not just a naming choice. `Ship24Provider` only ever calls the
  two endpoints tagged for that plan in the live OpenAPI spec: `POST /public/v1/trackers` to
  create a Tracker once ([register], capturing the `trackerId` it returns), and
  `GET /public/v1/trackers/{trackerId}/results` to fetch status by that id
  ([fetchStatus]). It deliberately never calls the combined `POST /public/v1/trackers/track`
  shortcut (same plan, but re-posts the tracking number every time - works, but doesn't match
  "create once, fetch by id") or `/public/v1/tracking/search` (a different, **per-call**-plan-only
  endpoint under a separate OpenAPI tag - calling it would require a per-call subscription this
  account doesn't have). `TrackingNumberRecord.trackerId` (`tracking_numbers.trackerId` column,
  schema v5) persists the id returned by `register` so it survives process death between refreshes.
- `TrackingProvider.register` returns `List<RegisteredTracker>` (one entry per tracking number
  the provider actually accepted - a rejected number is just absent, never thrown) rather than
  `Unit`, specifically so `RefreshTrackingUseCase` can persist each `trackerId` immediately via
  `PackageRepository.setTrackerId`. Even though Ship24's tracker-creation is itself documented
  idempotent (docs.ship24.com/tracking-api-reference: a repeat call with the same tracking number
  never creates a second Tracker), `RefreshTrackingUseCase` never relies on that: it only calls
  `register()` once per package ever, gated by `Package.isRegisteredForTracking`, and never at all
  once a package's status is `DELIVERED` - quota conservation must not depend on trusting a third
  party's own dedup behavior.
- A package is created `DELIVERED` directly (and therefore never registered) when
  `DeliveryStatusDetector.looksDelivered(email)` matches the originating email - this is the
  explicit product requirement ("don't register packages whose emails already show they were
  delivered"). `RefreshTrackingUseCase` also skips `DELIVERED` packages on every later refresh
  pass, since polling a shipment that will never move again would waste quota for nothing even
  though the spec only explicitly calls out *registration*.
- Suggestions are never registered. Only `ApproveSuggestionUseCase` creates a package from a
  suggestion's tracking number (at which point it becomes eligible for the *next* refresh cycle's
  registration pass) - there is no path from suggestion creation straight to the tracking provider.
- Ship24's `statusMilestone` enum doesn't distinguish "arrived in destination country" or "in
  customs" from plain transit - those map from specific `statusCode` values instead
  (`destination_arrival`, `customs_*`), checked before falling back to the milestone mapping. The
  courier-code → `Carrier` mapping in `Ship24Provider.mapCarrier` is best-effort (Ship24 doesn't
  publish an authoritative courier-code list) - unrecognized codes fall back to `UNKNOWN` rather
  than guessing wrong.
- `RefreshTrackingUseCase` picks the package's displayed status/description/last-update-time from
  the single most recent event by timestamp, across all of a package's tracking numbers - **never**
  gated on comparing that timestamp against the package's own `lastUpdateAtEpochMillis`. That field
  starts out as wall-clock creation time, which is almost always *later* than a provider's
  historical event timestamps on the very first refresh (a shipment delivered weeks ago has event
  dates in the past, but the package row was just created today) - a `>=` guard there silently
  discarded every correct status update forever, stuck at creation-time status. If a future change
  wants to guard against a provider returning a truly stale/incomplete event set, the baseline must
  be the latest event timestamp *previously recorded*, never wall-clock time.
- `TrackingNumberRecord.carrier` is corrected from `Carrier.UNKNOWN` to whatever Ship24's
  `TrackingStatusResult.carrier` reports, the moment a refresh sees it - `CarrierResolver`'s
  pattern match is sometimes deliberately left `UNKNOWN` (e.g. the AliExpress/Cainiao-to-Israel
  `RS...Y`/`RU...Z` shape - SPEC.md section 5.1/5.3 - specifically so "the provider's auto-detect"
  can fill it in later; this is that fill-in path actually being wired up.
- A carrier (Israel Post, UPS, DHL, FedEx, Cheetah, HFD, Cainiao) is never
  `Package.storeId` - `StoreDefinition.category` (`STORE` vs `CARRIER`, matching SPEC.md section
  5.3's own split) gates every place that sets it: `ScanMailboxUseCase`'s creation and merge paths,
  and `EnrichPackageDetailsUseCase`. A carrier wrongly recorded as the store (from before this
  category split existed, or because the only email seen so far was a carrier notification) is
  actively replaced the moment a real store is found - `EnrichPackageDetailsUseCase` re-queries
  every active package whose current `storeId` resolves to a `CARRIER`, not just ones missing a
  product name/image, and `RefreshTrackingUseCase` also checks Ship24's own event *text* for a
  recognizable store name (`StoreMatcher.matchStoreInText`) as a fallback hint.
- `EnrichPackageDetailsUseCase` takes an `EnrichPackageDetailsLogger` (default no-op in
  :core:domain, a real `Log.d`-backed `LogcatEnrichPackageDetailsLogger` wired in :core:data) so
  its mailbox search is debuggable via `adb logcat -s EnrichPackageDetails` on a real device -
  don't remove this seam, it's the only way to see why a given package's enrichment search did or
  didn't find anything without attaching a debugger.
- `linkedTrackingNumbers` returned by `fetchStatus` are added to the package's own tracking-number
  list without a second `register()` call - Ship24 models a carrier handoff as multiple physical
  tracking numbers under the *same* Tracker, not a second Tracker, so there's nothing new to
  register.

- An API key is optional. `TrackingProviderRegistry.priorityOrder()` lists only providers that have a
  key, so without one nothing is registered or marked registered, and status comes from emails and
  texts alone. Check `isAvailable` before any `fetchStatus`: one failed call stops the whole refresh.

## UI/device-testing fixes (post-Phase 6 bug pass)

- The app's language is chosen on the first onboarding page or in Settings (עברית / English / follow system) and
  defaults to follow system - see "In-app language choice" below. Without the override
  (`AppLocale.wrap`, applied in both `OnTheWayApplication.attachBaseContext` and
  `MainActivity.attachBaseContext`), an explicit choice would have no effect.
  It does **not** respect a per-app language set via system Settings on API 33+.
- `OkHttpImageCacheRepository.downloadAndCache` returns a `file://` URI (`file.toURI().toString()`),
  not a bare absolute path - Coil's String model mapper can't resolve a schemeless path to a
  fetcher, so images silently failed to load. `core:ui`'s `productImageModel()` additionally
  normalizes either shape at display time (wrapping a legacy bare path in `file://` on the fly), so
  images downloaded before this fix don't need a fresh scan to start rendering.
- A tracking event with no real time-of-day (Israel Post returns date-only events) is tracked via
  `TrackingEventData`/`TrackingEvent.hasTimeComponent` end-to-end into Room
  (`TrackingEventEntity.hasTimeComponent`) - `Ship24Provider.parseDateTime` sets it based on
  whether the raw string parses as a bare `LocalDate` vs an actual date-time. The Details screen's
  timeline must check this and use a date-only formatter when false; treating a fabricated
  midnight-UTC timestamp as a real local time renders as a misleading "02:00" in Israel (UTC+2/+3).
- Clipboard reads happen on window-focus-gained (`ViewTreeObserver.OnWindowFocusChangeListener` via
  `LocalView`, not `Lifecycle.State.RESUMED` via `LocalLifecycleOwner`) - Android 10+ blocks
  clipboard access while the Activity is resumed but the window doesn't yet have actual focus
  (e.g. a system dialog still on top), which is a real gap RESUMED alone doesn't cover, and was
  silently dropping the "tracking number found in clipboard" prompt (SPEC.md section 6).

## Notifications (Phase 5)

- `NotificationHelper.notify()` is `@SuppressLint("MissingPermission")`: AGP lint's data-flow
  analysis doesn't follow the `checkSelfPermission` early-return guard through to
  `NotificationManagerCompat.from(context)`'s `manager.notify()` field call (a known lint
  limitation, not a missing check) - the runtime check right above the suppressed call is real and
  must stay there.
- Scan-result notifications ("new packages detected" / "new suggestions pending") are one
  aggregate notification per scan, not one per item - `ScanMailboxUseCase`'s `ScanResult` only
  carries counts, not per-item summaries, and threading per-item detail through it wasn't worth
  the risk to its already-well-tested merge/dedup logic for this pass. Per-status-change
  notifications (in-transit, delivered, etc.) *do* carry a real `packageId` and deep-link to that
  package's Details screen via `MainActivity`'s `EXTRA_OPEN_PACKAGE_ID` intent extra, matching
  SPEC.md section 8's "tapping a notification opens the package screen" for those types.
- The periodic worker is scheduled from `OnTheWayApplication.onCreate()` with
  `ExistingPeriodicWorkPolicy.UPDATE` every process start (idempotent, cheap) rather than only once
  at onboarding - this is what makes the schedule survive a reboot or app update without a
  `BOOT_COMPLETED` receiver, since WorkManager's own persistence survives those but a one-time
  "schedule on first sign-in" call would not re-arm after a full data wipe or reinstall timing edge
  case.

## Known simplifications from this pass (Phases 4-6)

- SPEC.md section 10 lists API key entry as part of onboarding; it was only built into the Settings
  screen (Phase 6), not onboarding itself. Functionally equivalent (the key is required before
  tracking can work either way) but worth revisiting if onboarding is audited against the spec text
  literally.
- Per-store icons (SPEC.md section 10: "store icon") were not built - no icon asset set exists for
  the known stores yet. Package cards show the product thumbnail (or nothing) and a colored status
  chip only.

## 17TRACK provider / provider switching (Phase 7)

- 17TRACK has no separate tracker-id concept - its v2.4 API's own "Unique Record Key" is the
  tracking number itself, not an id it hands back from `POST /track/v2.4/register`.
  `SeventeenTrackProvider.register` returns `RegisteredTracker(trackingNumber, trackerId =
  trackingNumber)` for each accepted number - this is `TrackingProvider`'s own documented escape
  hatch for a provider with no separate id, not a workaround. `fetchStatus` always calls the
  read-only `POST /track/v2.4/gettrackinfo` (per the live docs, this reads a cached snapshot and
  doesn't trigger a new carrier fetch / doesn't cost additional quota), passing the tracking number
  itself as the "trackerId". Auth is the `17token` header (not `Authorization: Bearer` like
  Ship24) - `SeventeenTrackAuthInterceptor`. Every request omits `carrier` and always lets 17TRACK
  auto-detect it - this project's own `CarrierResolver` pattern-matching is independent of that,
  and guessing a wrong numeric carrier code at registration time would make auto-detection worse,
  not better.
- Since the provider is switchable in Settings, a `trackerId` returned by `register()` is only
  ever meaningful against the specific provider that issued it - routing a later `fetchStatus`
  call to "whatever is currently selected" would send a stale/foreign id to the wrong provider's
  API after any switch. `TrackingNumberRecord.providerId` (`tracking_numbers.trackingProviderId`
  column, schema v7) is set once, together with `trackerId`, and never changed afterward.
  `RefreshTrackingUseCase` depends on `TrackingProviderRegistry` (impl:
  `DefaultTrackingProviderRegistry`) rather than a bare `TrackingProvider`: it resolves
  `registry.activeProviderId()` (whatever's selected in Settings right now) only when registering
  a *new* number, but resolves a tracking number's own persisted `providerId` when fetching status
  for a number already registered - nothing injects a bare `TrackingProvider` anymore.
  `SettingsViewModel`/`OnboardingViewModel` read `UserPreferences.selectedTrackingProviderId`
  directly instead.
- `TestTrackingNumberFilter.looksLikeTestValue` (`:core:domain/detection/`) flags an obviously
  hand-typed placeholder tracking number (an all-zero/single-repeated-digit numeric payload, or a
  numeric payload under 1,000,000) so `RefreshTrackingUseCase` never registers it with a real
  provider - this exists because a real test package (`RS0000000001Z`) had been created manually
  during earlier-phase testing and would otherwise have burned real provider quota forever,
  returning NOT_FOUND. A package made entirely of such values is still marked
  `isRegisteredForTracking` (so it's never retried) even though `register()` is never actually
  called for it.
- **`AppDatabase` v6->v7 (adding `TrackingNumberEntity.trackingProviderId`) is the first schema
  change made after the device already held real tracked packages**, so it uses a real
  `Migration(6, 7)` (`AppDatabase.MIGRATION_6_7`, a single `ALTER TABLE ... ADD COLUMN`) instead of
  relying on `fallbackToDestructiveMigration`, which would otherwise have wiped every real package
  on the next schema bump. `fallbackToDestructiveMigration(true)` is kept as a fallback for any
  *other* version gap with no explicit `Migration`, but an explicit `Migration` always takes
  priority over it. **Any future schema change must add its own real `Migration` the same way** -
  the "pre-release, no data to preserve" era that justified pure destructive-migration is over.

## Progress bar colors / status-change notifications / Scan now feedback (bug-fix pass)

- **Corrected mid-pass, per the user's own follow-up correction**: `ShipmentProgressBar`
  (`:core:ui/pkg/PackageDisplay.kt`) does **not** color each of its 4 segments individually. All
  "filled" segments (index `< step`, see `progressStep()`) share **one** color, chosen by the
  package's current *stage* (independent of exactly how many segments that is): stage 1
  INFO_RECEIVED/STALE -> a stronger gray than the empty-segment gray (`SlateOnSurfaceVariant*`, not a
  separate color), stage 2 IN_TRANSIT/ARRIVED_IN_DESTINATION_COUNTRY/CUSTOMS -> blue, stage 3
  READY_FOR_PICKUP/OUT_FOR_DELIVERY -> violet, DELIVERED -> green (all four segments). EXCEPTION/
  FAILED_ATTEMPT override to red regardless of their own stage's normal color. This reuses
  `NormalizedStatus.pillColors(isDark).dot` as `NormalizedStatus.progressFillColor(isDark)` - the
  **same** accent color backs both the bar and the status pill for a given status, by construction,
  not by coincidence (`pillColors` itself is now `internal`, not `private`, so both the bar composable
  and unit tests can call it directly). An earlier version of this pass colored each of the 4
  segments independently (not-reached/completed/current/delivered/current-problem per segment) - that
  was a misunderstanding of the original request, replaced entirely once the user clarified; nothing
  of that per-segment design remains.
- The Details sheet (`DetailsScreen.kt`) did **not** have a progress bar at all before this pass -
  only the status pill. It now renders the same `ShipmentProgressBar` next to the pill. A prior
  request assumed parity with the Packages screen already existed here; it didn't, so this is new
  behavior, not a recolor of something pre-existing.
- Three places call `PackageRepository.applyStatusUpdate` (i.e. actually move
  `Package.normalizedStatus`): `RefreshTrackingUseCase.refresh()` (provider-driven, already
  notified), `ScanMailboxUseCase.recordEmailDerivedStatus()` (email-driven, live per-scan path -
  previously silent, a real bug: a carrier whose status comes entirely from email, e.g. Israel
  Post/Cainiao per SPEC.md 7.1, could change status with no notification at all), and
  `AmazonOrderPackageSync.sync()`'s existing-package branch (also previously silent). The last two
  are now collected into `ScanResult.statusChanges` (mirroring `RefreshResult.statusChanges`) and
  notified by `ScanMailboxWorker` the same way, gated on the status actually differing from what was
  recorded before (never on an email merely being newer).
- `AmazonOrderPackageSync` is shared by the live scan path (`ScanMailboxUseCase`) and the one-time
  `BackfillAmazonOrdersUseCase` catch-up, which has always discarded its `Result` return value. Its
  `Result` type is now `sealed interface { Created; Linked(statusChange: PackageStatusChange?) }` -
  enriching it to carry a status change costs the backfill caller nothing (it still ignores the
  return value), so backfill naturally stays silent with no extra flag needed. The same reasoning
  already applied to `BackfillEmailStatusUseCase`, which recomputes history via `applyStatusUpdate`
  directly and has never had any notification plumbing - that's correct and intentional, not a gap:
  recomputing old history must never notify, only a live scan's/refresh's real transition should.
- **Explicit product decision (asked, not assumed, per a SPEC.md-conflict check)**: "Scan now"
  keeps today's combined behavior - the same `ScanMailboxWorker` registers newly-found packages with
  a tracking provider *and* refreshes already-registered ones in one pass, whether triggered
  manually or by the periodic schedule, exactly as SPEC.md section 7 already documented ("same
  Worker as the email scan", no manual/periodic distinction). A stricter "refresh-only, never
  register" mode for the manual trigger was considered and explicitly rejected by the user in favor
  of the existing design - don't reintroduce that split without asking again.
- What "Scan now" actually lacked was **visible feedback**, not functionality: `ScanUiState.Running`
  carried `processed`/`total` but no composable ever displayed them, and `ScanUiState.Succeeded`
  (emails scanned/packages created/suggestions created) was never shown anywhere either - no toast,
  no snackbar. Fixed by: `OnTheWayTopBar` now shows `"סורק... (processed/total)"` while running, and
  a new `ScanUiState.Succeeded.packagesUpdated` field (deduped-by-package-id count of
  `ScanResult.statusChanges` + `RefreshResult.statusChanges` together, computed in
  `ScanMailboxWorker` and threaded through `ScanMailboxWorker.KEY_PACKAGES_UPDATED`) backs a short
  result-summary toast (`OnTheWayApp.kt`'s `scanSnackbarHostState`, reusing `OnTheWayToastHost`) shown
  once per `Succeeded`/`Failed` transition.

## Receipt/invoice false-positive suggestions (bug-fix pass)

- A real false suggestion (213970840561, an Anthropic subscription receipt number, source "לא ידוע" -
  unrecognized sender) exposed that the existing negative-context list (`ContextKeywords.negativeEnglish`'s
  "invoice number"/"invoice #") only ever *downgrades* a candidate to LOW confidence - it never
  suppresses one outright - and that `TrackingNoiseFilter.isBareAmbiguousDigitNoise`'s "drop
  entirely" rule was scoped to exactly 9-10 digit bare numbers (`value.length in 9..10`), so a
  12/13/15-digit ambiguous shape (FedEx-12/15, Israel Post's 13-digit domestic pattern) was never
  covered by it at all, regardless of context. A same-class false positive (227618340925) had been
  fixed before only by adding to the negative-context list - which explains why it didn't generalize
  to this one: downgrading to LOW still shows the user a Suggestion, it just doesn't auto-add it.
- Two new, independent rules, both scoped to *unrecognized senders with no shipping signal* (a known
  store's own sender, or any text naming a real carrier, is still exempt - see the Bar Ltd/AliExpress
  cases below):
  1. `TrackingNoiseFilter.isUnrecognizedLongNumericNoise` - the same "drop entirely" treatment as the
     existing 9-10-digit rule, extended to every other non-distinctive all-digit shape (12/13/15
     digits), gated on `hasKnownSender`/`hasShippingSignal` so it can't fire for those exempt cases.
  2. `ReceiptEmailFilter.looksLikeReceiptEmail(subject, bodyText)` - a *whole-email* classifier (not a
     ~40-char window around one match) for a payment receipt/invoice/subscription confirmation
     (Anthropic, Stripe, Paddle, PayPal, app stores, SaaS billing, ...), checked against the subject
     and the first 600 chars of the body. `DefaultTrackingNumberDetector.merge()` drops any
     non-distinctive-pattern candidate when this fires, same exemptions as above.
- **Why the "known sender" and "mentioned carrier" exemptions are load-bearing, not optional**: two
  existing, deliberately-designed scenarios share the *exact* bare-digit/no-formal-context shape the
  new rules target, and would have been wrongly swept up without them - (a) a *recognized* store's own
  ambiguous order number (SPEC.md 5.1 - e.g. AliExpress sending "Order number: 123456789012" with no
  tracking-context phrase at all) must stay a LOW suggestion, not be dropped, and (b) an *unrecognized*
  sender's email that still names a real carrier in the text with no formal tracking-context phrase
  (the Bar Ltd/"בר כל הארץ" case already covered by `StoreMatcher.matchCarrierInText`) must likewise
  survive. Both `DefaultTrackingNumberDetector.merge()` (live scan, via `Hit.mentionedCarrierStore`)
  and `PruneStaleSuggestionsUseCase.isNoise()` (retroactive, via `StoreMatcher.matchCarrierInText`
  against the stored snippet) apply the identical `hasKnownSender || hasShippingSignal` exemption
  before calling `isUnrecognizedLongNumericNoise` - letting them diverge would silently un-sync what
  a live scan accepts from what a later prune pass then rejects.
- `ReceiptEmailFilter`'s check does **not** run retroactively in `PruneStaleSuggestionsUseCase` - a
  stored `Suggestion` only ever keeps a masked snippet around the matched value, never the original
  subject or full body, so there's nothing for a whole-email classifier to read after the fact. Only
  `isUnrecognizedLongNumericNoise` (which needs just the value/pattern/storeId/snippet already stored)
  runs retroactively; a receipt-style false positive whose own snippet happens to carry a shipping
  signal would still need the live-scan-time `ReceiptEmailFilter` check to have caught it originally.
- This necessarily changes two previously-passing behaviors, both now covered by updated tests rather
  than left stale: an *unrecognized* sender's plain "Order number: ..." (no tracking-context phrase)
  and "Invoice Number: ..." email no longer produce even a LOW suggestion - they previously did,
  which is exactly the bug class being fixed. A *recognized* store's own order-number/invoice email
  is unaffected either way.

## Pull-to-refresh on Packages/Suggestions (bug-fix pass)

- Pull-to-refresh (`PullToRefreshBox`, Material 3) on both screens triggers the exact same action as
  the top bar's "סרוק עכשיו" button - deliberately *not* a new code path. `AppViewModel` already owned
  the single `scanNow()`/`scanState` pair (enqueues `ScanMailboxWorker` via `WorkManager`, observes its
  `WorkInfo` as `ScanUiState`) backing the shared top bar; `OnTheWayApp.kt`'s `OnTheWayAppContent` -
  which already holds that one `AppViewModel` instance and already collects `scanState` for the top bar
  and the result snackbar - now also passes `isRefreshing = scanState is ScanUiState.Running` and
  `onRefresh = appViewModel::scanNow` down into `PackagesScreen`/`SuggestionsScreen` as plain
  parameters. Neither feature screen (nor its ViewModel) touches `WorkManager` or duplicates any
  enqueue/observe logic - they just render whatever the one shared instance says. This is why there's
  no separate "pull-triggered scan" result path either: the same `LaunchedEffect(scanState)` in
  `OnTheWayAppContent` that shows the result/failure snackbar for the button fires for a pull-triggered
  run too, since it's watching the identical `StateFlow`.
- "Does not start a second scan" when a scan is already running needs no new guard code - it falls out
  of `ScanMailboxWorker` already being enqueued with `ExistingWorkPolicy.KEEP` (pre-existing, unchanged).
  Calling `scanNow()` again while `scanState is ScanUiState.Running` just re-enqueues against the same
  unique work name, which `KEEP` turns into a no-op; the pull indicator (`isRefreshing`) was already
  true from the running scan, so visually nothing changes beyond the indicator staying up.
- Both screens originally rendered their "list is empty" state as a plain, non-scrolling `Column`
  (`EmptyPackagesState` on Packages, an inline centered `Column` on Suggestions). `PullToRefreshBox`'s
  pull gesture is delivered via nested scroll, so a non-scrolling `Column` gives it nothing to attach
  to - pulling down over an empty list would silently do nothing. Both are now a `LazyColumn` with a
  single `item { ... Modifier.fillParentMaxSize() }` instead, which keeps a real (if trivial) scrollable
  participant in the tree even when there's nothing to scroll, so the pull still registers. The same
  reasoning applies to a short, non-empty list that doesn't fill the screen - already a `LazyColumn` in
  both screens' non-empty branch, so no change was needed there.
- No unit test was added for the "scan already running" case - there's nothing practical to test. The
  guarantee comes entirely from `ExistingWorkPolicy.KEEP` (framework behavior, untouched by this
  change), and `isRefreshing`/`onRefresh` on both screens are plain parameters with no new logic of
  their own; the only state involved (`scanState is ScanUiState.Running`) is a one-line boolean already
  implied by `AppChrome.kt`'s existing `isScanning` computation. Neither `:app` nor either feature
  module has Robolectric/Compose-UI test infrastructure to exercise the gesture itself.
- The Archive screen intentionally has no pull-to-refresh - nothing on it can change as a result of a
  scan (archived packages aren't refreshed), so there's nothing for a pull there to meaningfully do.

## Dark theme surface-role mapping / pull-to-refresh indicator exit (bug-fix pass)

- The details bottom sheet, the pull-to-refresh indicator's container, `AlertDialog`, `DropdownMenu`
  and a plain non-elevated `Card()` all rendered a generic Material-gray-black in dark mode instead of
  the app's navy, because none of them take an explicit `containerColor` - they read
  `MaterialTheme.colorScheme.surfaceContainerLow/Container/High/Highest`, which `DarkColors` in
  `Theme.kt` left unset (falling back to M3's own baseline palette). Fixed once, at the theme level:
  `surfaceContainerLowest/Low/Container/High/Highest` and `inverseSurface`/`inverseOnSurface` are now
  mapped onto the existing navy ramp (`BrandDarkSurface` -> `BrandDarkSurfaceVariant` ->
  `SlateContainerDark` -> `SlateOutlineDark`). `LightColors` is untouched - this was scoped to dark
  mode only. As a side effect (not a separate fix), the Packages screen's "notifications disabled"
  `FixItBanner` and all four `AlertDialog`s in the app (Packages archive-confirm, Suggestions
  approve-all, Details add-tracking-number, Archive) went from generic gray to on-brand navy for free,
  since they also rely on these same unset-by-default roles.
- The pull-to-refresh indicator's spinner color (`PullToRefreshDefaults.indicatorColor`, which defaults
  to `onSurfaceVariant`) is a deliberate, narrow exception to "theme level, not per component": it's
  passed explicitly as `color = MaterialTheme.colorScheme.primary` on the one `Indicator(...)` call in
  `OnTheWayPullToRefreshBox` (`:core:ui/PullToRefresh.kt`), rather than remapping `onSurfaceVariant`
  itself, which would also recolor every other muted/secondary text label in the app that relies on it.
- The indicator's *container* additionally gets its own explicit, narrow override too -
  `containerColor = MaterialTheme.colorScheme.surfaceContainerHighest` - one step lighter than
  `surfaceContainerHigh` (the same navy as the top bar, cards and the search field's `OutlinedTextField`
  background). Left on the shared `surfaceContainerHigh` role, the indicator blended into those
  surfaces instead of standing out against them; `AlertDialog` still reads `surfaceContainerHigh`
  unchanged (still "the card navy," per the original design choice) since this override is scoped to
  the one `Indicator(...)` call, not a theme-wide remap.
- **The Gmail-style "shrink in place" exit animation had a real bug, not just a tuning issue**: the
  wrapper's `LaunchedEffect` snapped `exitScale` back to `1f` immediately after flipping
  `effectiveIsRefreshing` to `false`, in the same coroutine with no suspension in between. Since M3's
  own `PullToRefreshState.animateToHidden()` (the thing that slides the indicator's position back to 0)
  only starts once `isRefreshing` reaches the real `PullToRefreshBox`, that premature `snapTo(1f)` made
  the indicator pop back to full visibility while M3's own slide-to-hidden animation was still
  mid-flight, reproducing the exact "still slides up" bug it was meant to fix. Root-caused by reading
  the real M3 1.5.0 source (`PullToRefreshModifierNode.onRelease`/`.update()` in `PullToRefresh.kt`):
  `distanceFraction` (the position driver) is pinned at its current value for as long as `isRefreshing`
  stays `true`, and only animates toward 0 on the instant it goes `false` - so the fix is to never reset
  `exitScale` back to `1` on the falling edge at all; it's left at `0` (invisible) until the *next*
  pull's rising edge resets it, by which point M3's own hide animation has had the entire intervening
  idle period to finish, unseen. Verified via `adb shell screenrecord` + frame-by-frame extraction
  (`opencv-python-headless`, no `ffmpeg` on this machine) on both Packages and Suggestions: the
  indicator's Y-position is 100% static for every sampled frame up to the one where it vanishes - no
  intermediate frame shows it elsewhere on screen. A single screenshot can't show this class of bug;
  it requires a recording and a frame-by-frame diff, not just a before/after still.

## Pull-to-refresh repeat-pulls bug / exit-animation redesign (bug-fix pass)

- **Real root cause of "pulling a second/third time on the same screen does nothing or looks cut
  off"**: the previous fix (above) held a *locally-delayed* copy of `isRefreshing` true for the
  whole 220ms shrink before passing it to the real `PullToRefreshBox`. M3's own nested-scroll
  connection (`PullToRefreshModifierNode.onPreScroll`/`onPostScroll`, read from the real 1.5.0
  source) refuses every pull gesture while `state.isAnimating` is true, and `state`'s own
  hide-position animation (`animateToHidden()`) only *starts* once the real `isRefreshing` reaches
  it - delaying that by the length of the shrink roughly doubled how long gestures stayed blocked
  after every refresh. Fixed by passing the real, **undelayed** `isRefreshing` straight to the
  outer `PullToRefreshBox` always - gesture availability is back to exactly stock timing, and this
  is now covered by `core:ui`'s `PullToRefreshExitControllerTest` (pure state-machine tests, no
  Compose UI/Robolectric infra needed) asserting that pull #2/#3/#4 reset to the exact same clean
  idle state as pull #1.
- With `isRefreshing` now undelayed, the visual "stays in place and shrinks" illusion can no longer
  be done by adding a compensating transform on top of the *real* `PullToRefreshDefaults.Indicator`
  (that was tried and breaks differently - see below). Instead, `OnTheWayPullToRefreshBox` renders
  the real stock `Indicator` only while *not* exiting, and swaps to a separate, static
  `ExitingIndicatorClone` composable the instant a refresh ends - a plain `Box` + `CircularProgressIndicator`
  clone of the same container/spinner look, positioned via an ordinary `Modifier.offset` fixed once
  at freeze time (`PullToRefreshExitController.frozenOffsetPx`, computed from `distanceFraction *
  maxDistancePx - containerSizePx`, mirroring the real indicator's own internal formula so there's
  no visible jump at the swap) and **not tied to `state` at all** for the rest of the shrink.
- **A compensating-transform version of this was tried first and produced a visibly wrong shrink**:
  applying `scaleX`/`scaleY` on a `graphicsLayer` wrapping the *real* `Indicator`, with a
  `translationY` canceling out `state.distanceFraction`'s continuing motion, shrank the circle
  asymmetrically ("swallowed from the top" - the top edge stayed fixed while only the bottom
  receded) instead of symmetrically into its own center. Cause: the real indicator's own position
  comes from a `translationY` baked *inside* its own graphics layer, invisible to the wrapper's
  layout bounds - the wrapper is still measured/positioned as if sitting at the indicator's
  untranslated (0,0) spot, so a default-center-pivoted scale shrinks toward a point nowhere near
  where the indicator visually sits. A `transformOrigin` compensation was tried next and was also
  visibly wrong - the static-clone approach above sidesteps the whole pivot problem by never
  needing a compensating transform in the first place. **Verify any future change to this exit
  animation with a frame-by-frame recording, not a single screenshot or a quick glance at the
  device** - this asymmetric-shrink bug was invisible in the first (pre-repeat-pull-fix) version's
  recording purely because jank happened to compress the whole shrink into one frame; it only
  became visible once the shrink started rendering multiple real intermediate frames.
- New shrink timing, also per explicit request: scale 1→0 over 300ms with a standard CSS ease-in
  curve (`CubicBezierEasing(0.42f, 0f, 1f, 1f)`), while alpha stays at 1 and only fades 1→0 over the
  *last* 120ms (`tween(120, delayMillis = 180)`) - both launched concurrently in
  `PullToRefreshExitController.onRefreshingChanged`. The spinner keeps spinning throughout since
  `ExitingIndicatorClone` always renders the real `CircularProgressIndicator` (indeterminate),
  never M3's pull-arrow variant.
- `IndicatorContainerSize`/`IndicatorSpinnerSize`/`IndicatorStrokeWidth` (`40.dp`/`16.dp`/`2.5.dp`)
  in `PullToRefresh.kt` mirror M3's own `PullToRefreshDefaults`-internal (not exported) constants of
  the same values, purely so `ExitingIndicatorClone` matches the real indicator's look - re-check
  these against M3's `PullToRefresh.kt` source if a future compose-bom bump changes them.

## Backup/install script hardening + light theme surface-role mapping (bug-fix pass)

- `scripts\backup-device-db.ps1` had the exact same PowerShell stderr/`$ErrorActionPreference` bug
  described under "Installing on the physical device" above, discovered when it aborted after
  pulling only `ontheway.db` and silently skipped `-wal`/`-shm`. Rewritten to never set
  `$ErrorActionPreference = "Stop"`, check only `$LASTEXITCODE` via a local `Invoke-AdbChecked`
  helper after every `adb` call, and wrap the whole body in `try/catch` with `exit 1` on any
  failure (missing adb, unknown package, a pulled file that's missing/empty, nothing found on
  device at all) and `exit 0` only once every present file is confirmed non-empty.
  `scripts\install-on-device.ps1` is new: it runs the backup script first, aborts without
  building/installing if that backup's exit code is non-zero, renames the backup folder with an
  optional `-Description`, then runs `gradlew :app:installDebug` and relaunches the app. Its first
  draft reintroduced the identical bug one level up - its own top-level
  `$ErrorActionPreference = "Stop"` was inherited by `backup-device-db.ps1` when invoked via `&` in
  the same PowerShell session/scope, breaking the backup the same way again. Fixed the same way:
  no script-level `ErrorActionPreference`, explicit `$LASTEXITCODE` checks, `-ErrorAction Stop` only
  on individual cmdlets (`Set-Location`, `Get-ChildItem`, `Rename-Item`) where a hard stop is
  actually wanted. **Every install to the device must go through this script now** - see
  "Installing on the physical device" above, which is the enforced rule; this section is the
  implementation history.
- `LightColors` in `Theme.kt` now gets the same `surfaceContainerLowest/Low/Container/High/Highest`
  + `inverseSurface`/`inverseOnSurface` mapping onto the app's own palette that `DarkColors` already
  had (see "Dark theme surface-role mapping" above) - left unset, these fell back to M3's own
  baseline (non-seeded) neutral-variant palette, which in a *light* scheme is a visibly
  purple-tinted light gray, not this app's white/off-white. This is what made the pull-to-refresh
  indicator's circle render "grayish-lavender" instead of a white Gmail-style card in light mode;
  fixing it at the theme level (not a per-component override) also fixed every `AlertDialog`,
  `DropdownMenu`, `ModalBottomSheet` and plain non-elevated `Card()` in light mode for free, the
  same way the dark-mode pass did. `DarkColors` itself was not touched.
- A genuine light-mode device state (forced via `adb shell cmd uimode night no`, confirmed to hold
  for the rest of the session rather than reverting quickly as an earlier session note suggested)
  was used to empirically verify every claimed bug before changing code. This refuted part of the
  original bug report: the progress bar's empty segments and the "הגיע לישראל" status pill did
  **not** actually render as dark navy in confirmed light mode - they already showed pale gray and a
  correct light-blue pill respectively. The likely explanation is that the original testing session
  coincided with the device's Samsung-scheduled dark-mode auto-toggle
  (`night_mode_start_time`/`night_mode_end_time` = 21:00/07:00) silently reasserting dark mode. The
  separable, valid part of that same request - empty segments should have *more* contrast against a
  white card - was still acted on: `ProgressTrackLight` (`Color.kt`, slate-200 `0xFFE2E8F0`) replaced
  `SlateContainerLight` (slate-100, near-indistinguishable from the card itself) as
  `progressEmptyColor(isDark = false)`'s return value in `PackageDisplay.kt`. Status pill colors
  needed no change - `pillColors(isDark = false)` already returned a light-tinted container + a
  stronger same-hue text color for every status, matching the request exactly.
- `android.text.format.DateUtils.getRelativeTimeSpanString` was found to produce broken Hebrew
  plural output on this device ("לפני דקה (1)", "לפני שעה (1)" instead of the correct singular with
  no trailing count) - this is the OS/OEM's own bundled relative-time plural resource, not anything
  this project's code or resources control, so it can't be patched from here. Replaced entirely by
  `core:ui/RelativeTime.kt`: `relativeTimeUnit()` (pure Kotlin, JVM-testable, floors to
  just-now/minutes/hours/days the same way `DateUtils` does at MINUTE_IN_MILLIS resolution) feeds a
  `@Composable relativeTimeText()` that calls `pluralStringResource` against this project's own
  `<plurals>` resources (`relative_time_minutes/_hours/_days` in `values`/`values-en` strings.xml),
  which use Android's real ICU `PluralRules` for `he` correctly - confirmed both by
  `RelativeTimeTest`'s unit tests (1/2/3+ for every unit) and on-device screenshots showing "לפני 5
  ימים"/"לפני שעתיים" rendering correctly. Used by `PackageCard`, `SuggestionsScreen`, and
  `AppChrome`'s top-bar "last synced" text - all three previously called `DateUtils` directly.
- Full light-mode screen audit (Packages, Suggestions, Archive, Settings incl. the tracking-provider
  and notification-frequency sections, the Details bottom sheet, the add-tracking-number
  `AlertDialog`, and the scan-result snackbar) found no other dark-mode-color or M3-default-tint
  leftovers once the `LightColors` surface-role mapping above was in place - every one of these
  reads the same theme-level roles, so no further per-screen or per-component fixes were needed.
  Screenshots saved to `design-ref/after/light_*.png`.

## System bar icon colors / app-theme-vs-system-theme mismatch (bug-fix pass)

- Two related bugs, both caused by code reading the phone's raw system theme instead of the app's
  own *effective* theme (the in-app Settings → מראה choice - `ThemeMode.LIGHT`/`DARK`/`SYSTEM`,
  resolved against `isSystemInDarkTheme()` only for `SYSTEM` - see `OnTheWayApp.kt`'s `darkTheme`
  computation): status/navigation bar icon colors, and (closer investigation of the "dark navy
  progress bar in light mode" report from the previous pass - see above) the progress bar/status
  pill colors themselves. Both are only visible when the in-app theme and the phone's system theme
  disagree - e.g. app set to בהיר while the phone's own scheduled dark mode has already kicked in,
  exactly the Samsung-schedule scenario flagged as a likely explanation in the previous pass's notes.
- **Status/navigation bar icons**: `MainActivity.onCreate`'s `enableEdgeToEdge()` picks a
  `SystemBarStyle` once, from the system configuration at that exact moment, and never re-evaluates
  - so the Activity window's icon color was permanently pinned to whatever the system theme was at
  cold start, drifting from the app's theme the instant a user picked an explicit light/dark
  override or the phone's own schedule flipped later. The clue that cracked this: M3's
  `ModalBottomSheet` (`ModalBottomSheet.android.kt` in the real 1.5.0 sources, read directly from the
  Gradle cache to confirm) creates its own separate dialog `Window` and sets
  `WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars =
  properties.isAppearanceLightStatusBars ?: contentColor.isDark()` - i.e. it decides from the
  *composition's own current content color* (which lives inside `OnTheWayTheme`, hence always
  correct), never from the raw system setting. `OnTheWayTheme` (`core:ui/theme/Theme.kt`) now does
  the analogous thing for the main Activity window: a `SideEffect` (reruns on every recomposition
  where `darkTheme` changes - an in-app toggle, or the system theme changing live while on
  `ThemeMode.SYSTEM`) calls `WindowCompat.getInsetsController(window, view)` and sets
  `isAppearanceLightStatusBars`/`isAppearanceLightNavigationBars` from the same resolved `darkTheme`
  boolean the color scheme itself is built from - not `isSystemInDarkTheme()`. Needed adding
  `androidx.core:core-ktx` (`libs.androidx.core.ktx`) to `core:ui`'s dependencies for
  `WindowCompat`, which it didn't need before. Since the main window's own state is now always
  correct for the app's current theme (not just "correct while the sheet's separate window is on
  top of it"), the "status bar flips back to wrong after the sheet closes" half of the bug needed no
  separate fix - the main window was never actually changed by opening/closing the sheet, it was
  always wrong underneath; fixing it directly means there's nothing to flip back to.
- **Progress bar / status pill colors**: `PackageDisplay.kt` (`StatusPill`, `ShipmentProgressBar`),
  `PackageCard.kt`'s placeholder-color background, `DetailsScreen.kt`'s placeholder-color
  background, and `SuggestionsScreen.kt`'s banner icon tint all called `isSystemInDarkTheme()`
  directly - bypassing the in-app theme override entirely and answering "what is the *phone* set
  to" instead of "what is the *app* rendering right now", which are different questions whenever
  they disagree. This is the real root cause of the previous pass's "dark navy progress bar in
  light mode" report not reproducing under a forced, confirmed-genuine light system theme - the
  report was accurate, just dependent on phone/app theme state the previous pass didn't control for.
  Fixed by a new `LocalAppDarkTheme` composition local (`core:ui/theme/Theme.kt`,
  `staticCompositionLocalOf { false }`), provided by `OnTheWayTheme` with the same resolved
  `darkTheme` value used for the color scheme and the system bars (one value, three consumers).
  Every one of the call sites above now reads `LocalAppDarkTheme.current` instead of
  `isSystemInDarkTheme()`. The only two legitimate remaining `isSystemInDarkTheme()` calls in the
  app are `OnTheWayTheme`'s own `darkTheme` default parameter (used only when a caller doesn't
  override it) and `OnTheWayApp.kt`'s `ThemeMode.SYSTEM` branch (the one place that's actually
  supposed to ask the system) - any future color-selection code must read `LocalAppDarkTheme.current`
  the same way, never call `isSystemInDarkTheme()` directly, for the same reason.
- Verified all four combinations (app light/dark × phone light/dark) on-device, forcing the phone's
  side via `adb shell cmd uimode night yes/no`: status bar icon color, progress bar/pill colors, and
  the status bar before/during/after opening the Details sheet, for each combination. All four
  behaved identically regardless of the phone's system theme, keyed only off the app's own setting.
  Screenshots saved to `design-ref/after/theme_combo{1,2,3,4}_*.png` (1=app light/phone light, 2=app
  light/phone dark, 3=app dark/phone light, 4=app dark/phone dark).

## Snackbar/toast style (bug-fix pass)

- The scan-result snackbar ("N אימיילים נסרקו · ...") previously used a hardcoded-dark style
  (`BrandDark` background, white text, `PillShape`) regardless of theme, which looked black and dull
  and didn't match the app's palette in light mode. Fixed by making `OnTheWayToastHost`
  (`:core:ui/pkg/PackageDisplay.kt`) theme- and type-aware: a new `ToastType` enum (`NEUTRAL`,
  `SUCCESS`, `ERROR`) rides alongside the message via a custom `SnackbarVisuals` subclass
  (`OnTheWayToastVisuals`), retrieved as `(data.visuals as? OnTheWayToastVisuals)?.type ?:
  ToastType.NEUTRAL` so a caller still using the plain `showSnackbar(message: String)` overload
  (unchanged in `DetailsScreen.kt`) falls back cleanly. A new `SnackbarHostState.showToast(message,
  type, actionLabel, duration)` extension function is the call site API; `OnTheWayApp.kt`'s
  `ScanUiState.Succeeded`/`Failed` branches use `ToastType.SUCCESS`/`ERROR` respectively.
- Colors: `NEUTRAL`/`SUCCESS` share one soft container (`SkyContainerLight` in light mode,
  `SlateContainerDark` in dark mode - a navy one step lighter than the cards) with dark-navy/light
  content color (`BrandDark`/`SlateOnSurfaceDark`); `SUCCESS` additionally shows a small green
  `Icons.Filled.CheckCircle`. `ERROR` uses a distinct soft-rose container
  (`RoseContainerLight`/`RoseContainerDark`) with rose text/icon color and
  `Icons.Filled.ErrorOutline`. An action label (e.g. "בטל") is always the app's blue
  (`BrandAccent`/`BrandSky`), regardless of type. Shape changed from `PillShape` to
  `MaterialTheme.shapes.medium` to match card rounding, with a 4dp shadow elevation.
- This is already the **one** shared snackbar style for the whole app - a repo-wide search found only
  this single `SnackbarHost`-hosting composable, used by both the scan-result snackbar
  (`OnTheWayApp.kt`) and `DetailsScreen.kt`'s copy-confirmation/add-tracking-number result messages.
  The Archive screen has no snackbar at all (its restore/delete actions are direct buttons, not an
  undo-snackbar pattern), so there was no separate "archive undo" style to unify.
- The `ERROR` variant has no easy real-world trigger (a scan rarely fails outright once it starts),
  and deliberately was **not** verified by disabling the device's network - an earlier attempt at that
  this same session (`adb shell svc wifi disable` over a wireless-debugging/ADB-over-Wi-Fi
  connection) severed the ADB connection entirely with no recovery short of the user manually
  re-enabling Wi-Fi on the phone. Verified instead by temporarily hardcoding
  `ToastType.ERROR` in place of `SUCCESS` in `OnTheWayApp.kt`'s `Succeeded` branch, installing via
  the mandated script, screenshotting both light and dark mode, then reverting before the final
  install. Screenshots saved to `design-ref/after/snackbar_{light,dark}_{success,error}.png`.
- Follow-up, same session: the `SUCCESS` toast's light-mode container/text (`SkyContainerLight`/
  `BrandDark`, shared with `NEUTRAL`) didn't read as a success state on its own - no color distinct
  from a neutral message, only the icon. `SUCCESS` now gets its own light-mode-only container
  (`EmeraldContainerLight`, `#ecfdf5`) and text/icon color (`ToastSuccessTextLight`, `#065f46`,
  `Color.kt`) instead of sharing `NEUTRAL`'s. `NEUTRAL` and dark-mode `SUCCESS` are unchanged -
  this is scoped to light-mode `SUCCESS` only, since that was the specific case called out as
  not reading as "success."

## Archive scroll position / manual-add immediate refresh / archivedAtEpochMillis (bug-fix pass)

- Archiving a package from Packages jumped it to the top of the already-open Archive screen, but
  reopening that screen later (navigating away and back) could still show whatever scroll position
  `NavHost`'s `restoreState` had saved from the *previous* visit, hiding the newly-archived package
  below the fold even though it now sorts first. Fixed by giving `ArchiveScreen` its own `remember {
  LazyListState() }` (plain `remember`, deliberately not `rememberSaveable`/`rememberLazyListState`,
  which is what was reinstating the stale position) so every fresh visit to the tab starts at the top.
- **A real bug in the original "jump to top" mechanism, found and fixed before it shipped**:
  archiving was implemented by having `PackageDao.archive()` bump `lastUpdateAtEpochMillis` to
  "now," reusing the Packages screen's own existing `ORDER BY lastUpdateAtEpochMillis DESC` sort key
  to also float the newly-archived item to the top of Archive. But `lastUpdateAtEpochMillis` means
  "last real status update" and is shown on the card (`relativeTimeText()` - see "Backup/install
  script hardening" above) - overwriting it with the archive timestamp meant a later *restored*
  package would display a fake recent update time and could jump to the wrong position in the main
  Packages list too. Fixed properly: a new nullable `archivedAtEpochMillis` column
  (`PackageEntity.kt`) is a separate sort key used only by `PackageDao.observeArchived` (`ORDER BY
  archivedAtEpochMillis DESC, lastUpdateAtEpochMillis DESC`, the second key only matters for rows
  with no `archivedAtEpochMillis` at all, i.e. pre-migration data); `archive()`/`unarchive()` now set/
  clear only this new column and never touch `lastUpdateAtEpochMillis`. Added via a real
  `Migration(9, 10)` (`AppDatabase.kt`, `ALTER TABLE packages ADD COLUMN archivedAtEpochMillis
  INTEGER`) per this file's own migration rule - no destructive migration, schema version bumped in
  the same change.
- **One real package had already been corrupted by the bug above before it was caught**: an
  AliExpress package (tracking `RS1740358127Y`) was archived and restored once during manual testing
  of the archive-scroll fix itself, which bumped its `lastUpdateAtEpochMillis` to that moment's
  wall-clock time even though its real last event (a `DELIVERED` tracking update) was hours earlier.
  Direct on-device SQL correction wasn't possible on this hardware/Android build (`run-as` can read
  app-private files but not write/create them on this device, and `adb root` is blocked by policy -
  see "Installing on the physical device" above) - so the fix rides inside `MIGRATION_9_10` itself: a
  generic, non-hardcoded `UPDATE` resets `lastUpdateAtEpochMillis` to `MAX(tracking_events.
  timestampEpochMillis)` for any package whose stored value exceeds its own latest real event
  timestamp (the exact signature this bug leaves behind), leaving every other package untouched.
  This runs with the app's own legitimate write permissions the next time it opens post-migration,
  and was verified on-device to have corrected exactly this one package.
- "Scan now"/pull-to-refresh registering a brand-new package (manual add via the FAB) only refreshed
  it on the *next* scan, not immediately - `PackagesViewModel.addPackageManually` now also launches
  `RefreshTrackingUseCase.refresh(userId)` in `viewModelScope` right after a successful add (fire-
  and-forget, so a slow provider call never delays the add-dialog closing). This is what actually
  registered the test tracking number with 17TRACK during that same manual-add testing session - see
  the dedicated rule on real-provider registration during manual testing under "Installing on the
  physical device" above, and the `TestTrackingNumberFilter` extension (sequential-digit runs, short
  repeating patterns) added as a direct result of that incident.

## Pull-to-refresh indicator shown for non-pull-triggered scans (bug-fix pass)

- The pull-to-refresh spinner on Packages/Suggestions appeared at the top of the list for *any* scan
  - including one started by the "סרוק עכשיו" button or the periodic background worker - not only
  one actually started by a pull gesture, because `OnTheWayPullToRefreshBox` forwarded the raw
  `isRefreshing` param straight into the real M3 `PullToRefreshBox`, and M3's own
  `PullToRefreshModifierNode.update()` (confirmed by reading the real `material3-android-1.5.0`
  sources) animates the indicator into view on *any* `isRefreshing` transition to `true`, regardless
  of what triggered it.
- Fixed with a `pullEngaged` gate in `OnTheWayPullToRefreshBox` (`core/ui/.../PullToRefresh.kt`): a
  local `var pullEngaged by remember { mutableStateOf(false) }`, combined with the real `isRefreshing`
  param into `effectiveIsRefreshing = isRefreshing && pullEngaged` - this, not the raw param, is what
  now reaches the real `PullToRefreshBox`/`Indicator`/`PullToRefreshExitController`. The wrapped
  `onRefresh` callback sets `pullEngaged = true` the instant a real pull-release fires (whether or
  not a scan is already running - M3's own `onRelease()` only calls through when *its* currently-
  forwarded `isRefreshing`, i.e. `effectiveIsRefreshing`, was still false at release time, which holds
  both for a fully idle pull and for a pull during an already-running non-pull-triggered scan); a
  `LaunchedEffect(isRefreshing)` (keyed on the **raw**, not effective, param - the real signal for
  "the scan actually ended") resets `pullEngaged = false` the moment the real scan ends, ready for
  the next cycle. Net behavior: button-only or periodic-worker scans never show the indicator; a
  pull while one of those is already running shows the indicator for the rest of that same scan
  without enqueuing a second one (`ExistingWorkPolicy.KEEP`, unchanged, already made this safe); an
  idle pull and a repeated pull both still work exactly as before - `effectiveIsRefreshing` is a pure
  synchronous derivation with no added delay, so this doesn't reintroduce the gesture-blocking bug
  described in "Pull-to-refresh repeat-pulls bug" above.
- Verified on-device via still screenshots timed around each gesture (not a screen recording this
  time - `adb shell screenrecord`'s raw frame buffer came out corrupted/mis-oriented for this test
  session when read back via OpenCV, while `adb shell screencap` is always correctly oriented):
  confirmed (a) the button alone never shows the indicator while "סורק..." is displayed, (b) pulling
  ~150ms after tapping the button - landing the release while that scan was still in flight - showed
  the indicator appear and then disappear together with the button's own scan completing, with no
  second "סורק..." cycle, and (c) two separate idle pulls back-to-back both correctly show the
  indicator appear and shrink away.

## In-app language choice / tab haptics / FAB side

- `AppLocale` (`:core:data`, `locale/`) owns the language choice (`AppLanguage.SYSTEM`/`HEBREW`/
  `ENGLISH`, default `SYSTEM`). It's stored in SharedPreferences, not `UserPreferences`' DataStore,
  because `attachBaseContext` runs before injection and needs it synchronously. `SYSTEM` takes the
  first system language that's Hebrew or English, and falls back to English when there is none.
- Changing the language calls `Activity.recreate()` from `SettingsScreen` or `OnboardingScreen`. The *application* context
  keeps the language it had at process start, so anything reading strings from it must re-wrap it
  first, as `NotificationHelper.localizedContext` does. Both ViewModels' `setLanguage` also re-runs
  `createChannels()`, which is what renames the channels in Android's own settings. `MainActivity.onCreate` sets the
  window's layout direction itself: `recreate()` reuses the old window, which otherwise stays LTR (or RTL).
- ViewModels never hold display text, only a string resource id (`AppMessage` in `AppViewModel.kt`).
  In composables outside composition (e.g. a `LaunchedEffect`), use `LocalResources.current`, not
  `LocalContext.current.getString` - lint fails on the latter. `StoreDefinition.displayName` in
  `:core:domain` can't be translated there; `PackageDisplay.kt`'s `localizedName()` handles the two
  Hebrew ones, so a new store with a Hebrew name needs an entry there too.
- Tracking event text from a carrier is shown as received, so it can be Hebrew in the English UI.
- The Packages FAB uses `FabPosition.End`: left in Hebrew, right in English (user-requested).
- Bottom tabs give a light tick (`HapticFeedbackConstants.CLOCK_TICK`) on tap (user-requested).
- If KSP fails with "Number of loaded files in snapshots differs", its incremental cache is stale,
  not the code: run `gradlew clean` and build again.

## Opening tabs (stuck on Suggestions after a notification)

- Tabs are opened only through `navigateToTab` in `OnTheWayApp.kt`, notifications included. A plain
  `navigate()` to a tab stacks it above Packages, and with `restoreState = true` on Packages every tap
  on that tab brought Suggestions straight back. Never pass `restoreTab = true` for Packages.

## Store orders without a tracking number (SPEC.md section 5.2.2)

- `StoreOrderEmailDetector` + `StoreOrderPackageSync` handle every store except Amazon (which has
  `AmazonOrderEmailDetector`/`AmazonOrderPackageSync`). The order is stored as a tracking number with
  `Carrier.STORE_ORDER` and a `StoreOrderReference` value (`ORDER:<store id or sender domain>:<order>`).
  Use `Carrier.isOrderReference` wherever a real tracking number is needed (display, copy, search,
  registration) - never compare with one of the two carriers.
- `RefreshTrackingUseCase` must not mark such a package registered while it has only order references:
  the real number that arrives later would then never be registered.
- AliExpress order emails carry no tracking number, and its "Package RS...Y" emails name their orders
  only inside links (`o_ids=`/`orderId=`). Read ids only from those parameters - the same links hold
  other 16-digit ids (`rowan_msg_id`).
- A new order package takes its `lastUpdateAtEpochMillis` from the email, not from the clock, or the
  next email of the same scan is rejected as older.
- An unrecognized store's suggestion keeps `"<sender name>\n<subject>"` in `snippet`; the Suggestions
  card and the notification read both from there (no schema change was needed).
- `BackfillStoreOrdersUseCase` runs once per install from `ScanMailboxWorker`
  (`UserPreferences.storeOrdersBackfilled`) and again from Settings' email-history refresh.

## SMS scanning and pickup points (SPEC.md section 4.1)

- `ShipmentSmsParser` / `ScanSmsUseCase` (`:core:domain`, `sms/` and `usecase/`), `InboxSmsSource`
  (`:core:data`). Called from `ScanMailboxWorker` after the mailbox scan; the watermark is
  `UserPreferences.smsScannedUntilEpochMillis`. The first run never notifies about status changes.
- `CheetahSmsParser` holds Cheetah's wordings. A package it opens gets `Carrier.CHEETAH`, which is in
  `PROVIDER_UNSUPPORTED_CARRIERS` to save quota. Its emails (`CheetahDelivery@chita-il.com`) are not read: don't
  add that domain to `KnownStores` without stopping "(חבילה 104000001)", Cheetah's internal number, from becoming
  a tracking number. `PickupPoint.courier` decides whether Israel Post's page may be loaded.
  Cheetah has no public source for opening hours (checked January 2027): chitadelivery.co.il/branches says they
  are in the message, and tracking at chitadelivery-cx.com needs a phone code.
- `HfdSmsParser` holds HFD's wordings (signed "Epost", sent from 052-999-7777), with `Carrier.HFD` treated like
  `CHEETAH`. Packages go by HFD's own 8-digit number, the only one in all its messages. The survey after collecting
  has no number, so it is matched by its link (`PickupPointRepository.trackingNumberByLink`). Opening hours can't be
  read: the link's page asks for a phone number and checks for robots. Its emails (`noreply@mail.hfd.co.il`) hold
  the same texts and are not read for pickup details.
- `ParcelHomeSmsParser` holds Parcel Home's wording (`Carrier.PARCEL_HOME`, also treated like `CHEETAH`). Its opening
  hours come with the message (`Pickup.hours`), so `pickup_points.openingHours` can be set with no
  `detailsFetchedAtEpochMillis`. No message follows the pickup, so the user archives the package.
- The app never opens a link found in a message by itself. Israel Post's "I collected it" link
  (`PickupPoint.confirmUrl`, trusted hosts only) opens solely from the user's tap plus a confirmation
  (the other couriers' open straight from the tap, user-requested);
  never open it while testing, it reports a real parcel as collected.
- israelpost.co.il answers plain HTTP clients with a 403 block page. `IsraelPostPageLoader` therefore uses
  a real, undisguised `WebView`, only while the user has that package open, at most every 12 hours. Don't
  replace it with OkHttp plus a fake browser User-Agent, and don't call it from a background worker.
- The page writes hours right to left ("18:00-08:00"); `IsraelPostPageParser` takes the earlier time as
  the opening time. `OpeningHours` days are Sunday = 1 to Saturday = 7.
- `pickup_points` (schema v11, `confirmUrl` v12, `courier` v13) is keyed by tracking number. The card shows only while the package's
  status is READY_FOR_PICKUP.
- "Open now"/"closed" is computed from the weekly hours and the current time in Israel (`currentIsraelTime`),
  never stored.
- Sharing sends `PickupShareImage`, drawn off screen by `RenderToBitmap`, with `shareCaption` under it;
  `pickupMessage` (the full text) is only the fallback. Texts are for WhatsApp: `*` means bold, and a link
  can't be hidden behind a word. Don't make a link bold, the closing `*` could end up inside it. Files go
  through `FileProvider` (`cache/shared` only).
- A provider event's source label comes from its tracking number's `providerId`, which never changes.
