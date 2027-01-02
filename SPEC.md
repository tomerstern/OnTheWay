# Specification: Package Tracking App (Android) – "OnTheWay"

## 1. Goal
A native Android app for personal use that connects to a Gmail account, scans the mailbox and detects
shipment tracking numbers, adds them to the app, tracks shipment status via an external tracking service,
sends notifications on every update, and offers to archive packages after delivery.

Both Gmail and the tracking service's API key are optional (user-requested, so the app can be given to
other people). Without Gmail, packages come from text messages (section 4.1) and manual adding (section 6).
Without a key, status comes from emails and text messages only.

Phase 1: single user, Android only, installed directly from Android Studio (not via Play Store).
The code must be ready for future expansion to iOS and to additional users (see section 11).

## 2. Tech Stack
- Kotlin, Jetpack Compose, Material 3
- minSdk 26; targetSdk/compileSdk: latest stable version
- Architecture: MVVM + Clean Architecture, Hilt for DI
- Room for the local database
- WorkManager for background work
- Ktor Client or Retrofit + kotlinx.serialization for networking
- Coil for image loading
- Google Identity Services: Credential Manager for sign-in, AuthorizationClient to request the Gmail scope
- Gmail REST API, scope: https://www.googleapis.com/auth/gmail.readonly
- DataStore for settings; Android Keystore / EncryptedSharedPreferences for the API key

## 3. Module Structure (KMP-ready)
- :core:domain – pure Kotlin only (no Android dependencies): models, use cases, interfaces,
  tracking-number detection logic. Must be portable to Kotlin Multiplatform.
- :core:data – implementations: Room, Gmail, tracking providers, DataStore
- :feature:packages, :feature:suggestions, :feature:details, :feature:archive, :feature:settings, :feature:onboarding
- :app

Key interfaces in domain:
- MailSource – reads emails (implementation: GmailMailSource)
- TrackingProvider – registers and fetches tracking (implementations: Ship24Provider, SeventeenTrackProvider; switchable in settings)
- TrackingNumberDetector – extracts candidates from an email
- CarrierResolver – identifies the carrier by pattern/prefix

## 4. Email Scanning
- Source: Gmail only, single account, optional. It can be skipped in onboarding, and connected or
  disconnected later in Settings. Packages and settings stay as they are either way. Connecting a different
  account scans that mailbox from the beginning.
- Without Gmail, the same scheduled and manual scans still run, for text messages, tracking and automatic
  archiving.
- Initial scan: last 30 days.
- Incremental scan: every 15 minutes (PeriodicWorkRequest, the Android minimum) using the Gmail History API
  (persist the last historyId). If the historyId has expired, fall back to a full scan of the last 30 days.
- Scope: the entire mailbox (including Promotions/Updates categories), excluding Spam and Trash.
- "Scan now" action on the main screen (pull-to-refresh) and in settings.
- Full support for emails in Hebrew and English.
- An already-scanned email is never scanned again (persist messageId).

### 4.1 Text message (SMS) scanning
- Optional and off by default (user-requested addition). Turning it on is what asks for the
  READ_SMS permission - in Settings or in onboarding. It runs as part of every scan: the first one looks back 30 days, later ones only
  at messages received since.
- A message counts when it names a tracking number the app already follows and reports a shipping status.
  Only Israel Post's, Cheetah's, HFD's (Epost) and Parcel Home's messages may also open a new package. All other messages are ignored; no message is
  stored whole, logged or sent anywhere.
- The app never opens a link from a message by itself, since a sender name can be faked. Israel Post's
  "press after collecting" link is kept (only for an address Israel Post really uses) and offered as a
  "Confirm pickup" button, which asks before opening it. Cheetah's link opens from its button without asking; it is also
  the only source for its opening hours, so its button says so. HFD's
  link opens the same way; its page asks for the recipient's phone number before showing the hours.
  Parcel Home's link only explains how to collect and isn't offered; its opening hours are in the message itself.
- A package opened from Cheetah's, HFD's or Parcel Home's message is followed by that courier's messages only and never registered with a
  tracking provider, to save quota. It stays "ready for pickup" until the user archives it, except that HFD's
  after-collection survey marks the package it belongs to as delivered.
- "Share" on the pickup card sends a picture of the package and its pickup card (always in light colours,
  without "open now" and days left) to an app the user picks. Its caption holds only the Waze link and the
  confirmation link, written for WhatsApp (`*` for bold). If the picture can't be made, the full details
  are sent as text.
- "Open now" / "closed" is worked out from the weekly hours and the current time in Israel, every minute
  while the package is on screen.
- "Waiting for collection" messages also give a pickup point: name, address and shelf code. Israel Post has
  no public API for the rest, so while the user is viewing such a package the app opens Israel Post's page
  for it (address built from the tracking number) and reads the opening hours, last collection day and
  location. If the page can't be read, the message's own details are shown with a link to the page.

## 5. Tracking Number Detection
### 5.1 Candidate Extraction
- Scan subject + body (text/plain, and text/html after stripping tags) + tracking links in href attributes
  (e.g. parameters such as tracking=, trackingNumber=, nums=).
- Known patterns (at minimum):
  - UPU S10 (international post): ^[A-Z]{2}\d{9}[A-Z]{2}$ + mod 11 check-digit validation
  - Cainiao / AliExpress: LP\d{14}, CN..., YANWEN, etc.
  - UPS: ^1Z[0-9A-Z]{16}$
  - FedEx, DHL, USPS, Amazon (TBA\d{12}), Temu, Shein, Israel Post domestic
- Context keywords in Hebrew and English that raise confidence: "מספר מעקב", "משלוח", "נשלח",
  "tracking number", "shipped", "on its way", "track your package", etc.
- Context that lowers confidence: order numbers, phone numbers, coupon codes, invoice numbers.
- A bare, non-distinctive numeric match (no carrier prefix/suffix - FedEx-12/15, Israel Post's
  13-digit domestic shape, a generic 9-digit local-courier id, ...) from an unrecognized sender never
  becomes even a Suggestion unless something nearby actually indicates shipping: a tracking-context
  keyword (above), or a real carrier named in the text. A recognized store's own sender is exempt
  (its ambiguous order number may still become a low-confidence Suggestion). This also means a
  payment receipt, invoice, or subscription confirmation (Anthropic, Stripe, Paddle, PayPal, an app
  store, any SaaS billing email, ...) from an unrecognized sender never produces a Suggestion from its
  receipt/invoice/transaction number, whether or not that number happens to match a known
  tracking-number shape.

### 5.2 Confidence Score
- High confidence (standard pattern + valid check digit, or strong context + known sender) → add automatically.
- Low confidence / non-standard number → goes to "Suggestions" and awaits user approval (Approve / Link / Reject).
  "Link" opens the list of active packages and adds the number to the one picked instead of opening a new package.
  A rejected number is never suggested again.
- Deduplication: the same tracking number is never added twice.

### 5.2.1 Amazon Orders Without a Tracking Number
- An Amazon shipment-status email (Hebrew or English) that names no real carrier tracking number at
  all is still added automatically (known sender, so no Suggestion is needed) - keyed by Amazon's own
  order number plus an internal shipment id, since one order can ship in several shipments.
- The order confirmation itself ("Ordered: ...") already opens the package, before anything has shipped.
- Product name and image come from the same email, as for any other store; store = Amazon, carrier =
  Amazon Logistics unless a later email names a real carrier.
- Status only ever comes from Amazon's own subsequent emails (Shipped → Out for delivery → Delivered,
  plus delay/problem notices), added to the timeline with source = email - these packages are never
  registered with a tracking provider (nothing real to track by number).
- If a later email for the same order names a real carrier tracking number, it's attached to the same
  package like any other tracking number.
- The Details screen shows the order number instead of a tracking number for these packages, with a
  button opening Amazon's own tracking page in the browser.

### 5.2.2 Other Stores' Orders Without a Tracking Number
- An order email that names only an order number (order confirmed, order shipped, ...) opens a package
  right away, so there is a page with the product name and image to follow, and a tracking number can
  be added to it by hand later.
- **Known store** (section 5.3): the package is added automatically. **Unrecognized store**: a
  Suggestion only, and only when the email mentions shipping. Tickets, travel, restaurants, and
  replied-to or forwarded emails are never suggested.
- Status comes from the store's later emails about the same order (their subject only). An order with
  no tracking number is never registered with a tracking provider.
- When an email connects a real tracking number to the order, the number joins the order's package.
  Several orders shipped in one parcel become one package.
- "How did it go?"/delivered/cancelled emails only update an order already in the app, never open one.
- One-time catch-up: AliExpress orders from the last 60 days that are still on their way and have no
  parcel yet are added after the first scan of the version that introduced this.
- The Details screen shows the order number instead of a tracking number, with a button opening the
  order's page on the store's site where the address is known (currently AliExpress).

### 5.3 Known Stores and Senders
AliExpress, Amazon, Temu, Shein, iHerb, eBay, KSP, and carriers: Israel Post, UPS, DHL, FedEx,
Cheetah, HFD, Cainiao and more. The list must be extensible in code (configuration file). The sender is
used to identify the store and display its icon.

### 5.4 Product Details Extraction
- Product name, store name, order number – when extractable from the email (a dedicated parser per major
  store + a generic fallback).
- Product image: look for img tags in the email that point to the store's CDN (e.g. alicdn.com,
  m.media-amazon.com, img.kwcdn.com) and choose the most suitable image. Download and store it locally
  (cache) so it is not lost.
- If no image is found – show a placeholder based on the store icon.
- The user can edit the product name manually.
- Mailbox searches used for enrichment/backfill (finding the original order/shipping email, and
  finding every email from a known store for the one-time Amazon-order backfill) only look back 1
  year – an email, and therefore a package, older than that is never created or enriched from it.

## 6. Manual Add
- FAB "Add package": tracking number (required), product name (optional), store (optional).
- Clipboard detection: when the app gains focus, if the clipboard contains text that looks like a tracking
  number (per the detection engine in section 5) and does not already exist in the app – show a
  banner/Snackbar: "Tracking number found in clipboard: XXXX – add it?" with an Add button. Do not suggest
  the same value again after the user dismisses it.

## 7. Shipment Tracking
- An API key is optional. Without one no provider is ever called, and a key added later starts tracking the
  packages that are still active.
- Default provider: Ship24 (API key entered in the settings screen). Additional implementation: 17TRACK.
  Switchable in settings.
- Carrier detection: first by pattern/prefix (CarrierResolver); if not identified – the provider's auto-detect.
- Status refresh: every 15 minutes, in the same Worker as the email scan (configurable in settings:
  15 min / 30 min / 1 hour). Respect rate limits and apply backoff on errors. Manually tapping "Scan
  now" runs this identical Worker on demand - it shows live progress while scanning and a short
  result summary (emails scanned / new packages / packages updated) when it finishes, same as the
  periodic run, with no special-cased "refresh only" behavior for the manual trigger: registering a
  newly-found package and refreshing already-registered ones both happen in the one combined pass,
  same as the scheduled run. Pulling to refresh on the Packages or Suggestions screen triggers this
  exact same action (same Worker, same combined scan-plus-refresh, same result summary) - there is
  no separate "refresh" code path. If a scan is already running (from the button, a pull, or the
  periodic schedule), the pull-to-refresh indicator just reflects that running scan rather than
  starting a second one. The Archive screen has no pull-to-refresh, since nothing there can change
  from a scan.
- Full history: store every event (date, time, location, description, normalized status). Translation of
  descriptions is not required.
- Normalized statuses: INFO_RECEIVED, IN_TRANSIT, ARRIVED_IN_DESTINATION_COUNTRY, CUSTOMS,
  OUT_FOR_DELIVERY, READY_FOR_PICKUP, DELIVERED, FAILED_ATTEMPT, EXCEPTION, NOT_FOUND, STALE.
- Linked tracking numbers: a package can hold multiple tracking numbers. If the provider returns a new
  tracking number (e.g. handoff from Cainiao to Israel Post), a new email arrives with the same order
  number, or the user adds one manually from the package screen – add the new number to the same package
  and track it as well. History is displayed merged.
- Stop tracking: a package with no update at all for 365 days → status STALE, refreshing stops,
  it stays in the list with an indicator. Tracking can be resumed manually.
- No tracking of year-old shipments: an email more than 1 year old never creates or enriches a
  package (see section 5.4). This is separate from the STALE indicator above, which is about a
  package that stopped updating, not about how old the underlying shipment is.

### 7.1 Email-derived status (zero provider quota)
- Both Ship24 and 17TRACK have real per-account limits too small for this app's actual monthly volume
  (Ship24's free tier: ~10 shipments/month; 17TRACK's own API access is a one-time trial, not an
  ongoing free tier). Rather than pay for a provider plan, the app gets most status updates for free
  from the emails it already scans: Israel Post and AliExpress/Cainiao send an email at most of the
  same milestones a provider would report ("arrived in your country/region", "ready for pickup" with
  a pickup-point address, "out for delivery", "delivered"), including Hebrew-language Israel Post
  notices.
- `EmailStatusDetector` (`:core:domain`) matches an email's subject/body against phrase lists (English
  and Hebrew) for a small, deliberately limited set of unambiguous milestones: ARRIVED_IN_DESTINATION_
  COUNTRY, CUSTOMS, OUT_FOR_DELIVERY, READY_FOR_PICKUP, DELIVERED (reusing the existing
  `DeliveryStatusDetector` phrase list). It never emits IN_TRANSIT from email text, since that phrasing
  is too generic to be a reliable signal.
- Every `TrackingEvent` carries a `source` (EMAIL, SMS or PROVIDER) so the two origins can be merged into one
  timeline per package/tracking number without losing provenance. `ScanMailboxUseCase` records an
  EMAIL-sourced event (and advances the package's displayed status, never regressing a more recent
  update) as soon as a scanned email matches, at no provider cost.
- Provider registration is skipped (deferred, re-checked on the next refresh pass, never marked as
  permanently skipped) when a package is covered by email updates: its carrier is Israel Post or
  Cainiao, *and* either it was created recently or an EMAIL-sourced event for it arrived within the
  last **N days** (default 5, user-configurable in Settings). Once that coverage window lapses with no
  further email, the package falls back to normal provider registration. Delivered packages are never
  registered, regardless of source.
- Quota awareness: since neither provider exposes a "quota remaining" API, the app tracks its own
  count of registrations made per provider locally (`ProviderQuotaRepository`), matching each
  provider's real plan rather than one generic rule: Ship24 renews **monthly on a fixed date** the
  user enters in Settings (e.g. the 14th of each month); 17TRACK's free-trial key is a **one-time
  total that never renews**, shown as "remaining X of Y". Settings lets the user edit both `used` and
  `limit` directly, to reconcile the local count with the provider's own dashboard (e.g. usage from
  before this tracking existed, or from outside the app). When a provider's configured limit is
  reached, new registrations fall back to the next provider in priority order (Ship24 first, 17TRACK
  as fallback) rather than being abandoned; if every provider is exhausted, registration is deferred
  until a later refresh pass – packages already covered by email updates are naturally unaffected,
  since they were never competing for that quota in the first place. Which provider a tracking number
  is registered with is pinned at registration time and never changes afterward, even as the
  preferred provider for *new* registrations shifts with quota.
- The Details screen's timeline shows a small icon per event indicating its source (email, text
  message or tracking provider) and a label naming it: Gmail, SMS, Ship24 or 17TRACK.
- Text messages (section 4.1) count as coverage exactly like emails do.

## 8. Notifications
- Send a notification for every event. A separate Notification Channel per type:
  1. New package detected
  2. New suggestion awaiting approval
  3. In-transit status update
  4. Arrived in Israel / in customs
  5. Out for delivery
  6. Ready for pickup (including the pickup point address if available)
  7. Delivered
  8. Problem / delay / failed delivery attempt
- Settings screen: an on/off toggle per type.
- No quiet hours.
- No pickup reminders.
- The "Delivered" notification includes an "Archive" action button.
- Tapping a notification opens the package screen.
- Request the POST_NOTIFICATIONS permission (Android 13+) during onboarding.
- A status-change notification fires for any real status transition on an existing package,
  regardless of whether it was detected from the tracking provider or, at zero provider-quota cost,
  directly from a scanned email (section 7.1) - both are live, user-facing changes and are notified
  the same way. Recomputing a package's history during a one-time mailbox backfill (section 5.4/7.1)
  never notifies, even if it touches the same `normalizedStatus` field, since nothing new actually
  just happened.

## 9. Archive
- Archiving is manual by default, but a Settings option lets the user opt into automatic archiving
  after delivery: never (default), immediately on delivery, or after a configurable number of days -
  superseding this section's original "never automatic" design per the user's own request. With the
  setting left at "never", behavior is unchanged from the original design.
- After delivery: offer to archive – in the notification and on the package card in the list (button).
  Still offered even when auto-archive is enabled, in case the user wants to archive sooner than the
  configured delay.
- Separate archive screen. Kept forever. Option to restore from the archive and to delete permanently
  (with confirmation).

## 10. User Interface
- The app UI is available in Hebrew (full RTL) and English (LTR). The language is user-selectable on
  the first onboarding page and in Settings (Hebrew / English / Follow system, default Follow system), superseding this section's original
  Hebrew-only design per the user's own request. "Follow system" uses English when the system
  language is neither Hebrew nor English. The add-package button sits on the left in Hebrew and on
  the right in English.
- Material 3 / Dynamic Color. Dark mode is user-selectable in
  Settings (Light / Dark / Follow system, default Follow system) - an explicit in-app toggle,
  superseding this section's original "always follows the system setting, never an in-app toggle"
  design per the user's own request.
  All strings in strings.xml (Hebrew in the default folder), so additional languages can be added later.
- Main screen: list of active packages, sorted by last update. Each card shows:
  product thumbnail, product name, store icon, colored status chip, last-update description and relative time,
  and a 4-step progress bar: step 1 "נקלט" (info received), step 2 "בדרך" (in transit, including
  arrival in the destination country/customs), step 3 "מחכה לאיסוף" (out for delivery/ready for
  pickup/a failed delivery attempt), step 4 "נמסר" (delivered). All filled segments (up to and
  including the current step) share one color for the package's current stage - stage 1 a strong gray
  (distinct from the empty/not-yet-reached gray), stage 2 blue, stage 3 violet, stage 4/delivered
  green across all four segments - except an exception or a failed delivery attempt, which colors
  every filled segment red regardless of stage. Unfilled segments always stay the neutral
  not-yet-reached gray. The status pill's own accent color always matches the bar's fill color for
  that stage. The same progress bar (same fill colors) also appears on the Package screen, next to
  its status pill.
  Top banner when there are pending suggestions. Pull-to-refresh. FAB for adding.
- Suggestions screen: list of pending numbers with the email snippet where each was found, Approve/Link to package/Reject buttons.
- Package screen: large product image, product name (editable), store, order number, all tracking numbers
  (with copy button, and a button to add another tracking number manually to the same package), carrier,
  the same 4-step progress bar as the main screen's cards, full event timeline, "Archive"/"Restore" (the
  latter when already archived) and "Delete" buttons.
- Archive screen.
- Settings screen: Gmail account + connect/disconnect, tracking provider selection + API key, refresh
  interval, notification toggles, "Scan now", last sync status.
- Onboarding: one page per step, with "step 2 of 4" and a progress bar, and a way back. Every step can be
  skipped: (1) SMS scanning, with the language choice, (2) Google sign-in and Gmail permission, (3) exemption from battery
  optimization (so WorkManager runs on time) and the notification permission, (4) API key entry.

## 11. Data, Security and Future Expansion
- All data is stored locally only (Room). No cloud sync in phase 1.
- The API key is stored encrypted (Keystore). Never store tokens or keys in code or in git.
- Every DB entity includes a userId (even though there is currently a single user). It is set once and does
  not change when Gmail is connected, disconnected or switched.
- Future expansion (do not implement now, but do not block it):
  - iOS: domain logic (including tracking-number detection) in pure Kotlin, ready to move to KMP.
  - Additional users: a future move to a backend server that holds the API key, receives webhooks from the
    tracking provider and sends push notifications (FCM). TrackingProvider must be abstract enough to be
    replaced by a BackendProvider.
  - The gmail.readonly scope is "restricted" by Google – use by anyone beyond registered test users will
    require Google app verification and a security assessment.
- Package sharing is not required (maybe in the future).

## 12. Google Cloud Setup (walk the user through it step by step)
1. Create a project in Google Cloud Console and enable the Gmail API.
2. OAuth consent screen: External, Testing mode, add the user's account as a test user.
3. Create an OAuth Client of type Android with the package name and the SHA-1 of the debug keystore.
4. (In Testing mode the refresh token may expire after 7 days – handle re-authentication smoothly,
   with a "Sign-in required" notification.)

## 13. Development Phases
1. Project skeleton, modules, Hilt, Room, navigation, RTL, theme.
2. Tracking-number detection engine in domain + comprehensive unit tests (sample emails in Hebrew and
   English from each store; positive and negative cases).
3. Google sign-in + Gmail scanning (initial and incremental) + product name and image extraction.
4. Ship24 provider + CarrierResolver + history + linked tracking numbers.
5. WorkManager every 15 minutes + notifications by type.
6. UI screens: main, suggestions, package, archive, settings, onboarding, clipboard.
7. 17TRACK provider as an alternative.
8. Testing on a real device and documenting build and install instructions in README.

## 14. Acceptance Criteria
- A shipping email from AliExpress/Amazon/Temu is added automatically within 15 minutes, with product name
  and image when available.
- The app can be set up and used without Gmail and without an API key.
- A non-standard number appears in Suggestions and is not added without approval.
- A tracking number in the clipboard is offered for adding when the app is opened.
- A status change produces a notification of the matching type, and no notification is sent for a disabled type.
- Delivery produces a notification with an Archive button; a package is archived automatically only
  if the user has opted into that in Settings (section 9) - off by default.
- A new tracking number returned by the provider is added to the same package and starts being tracked.
- The app is displayed in Hebrew (RTL) or English (LTR), by the system language or as chosen in the app, and supports dark mode.
