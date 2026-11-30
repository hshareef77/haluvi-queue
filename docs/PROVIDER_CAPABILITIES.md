# Haluvi Queue provider capability research

Research snapshot: 30 November 2026. Public pages and the requests made by their own web clients were checked over HTTPS. This is an integration assessment, not provider authorization. Structured GET feeds are used only for display and tracking; no provider-side changes are submitted.

## QueueBee and Maldivian deployments

QueueBee's published product information describes a companion mobile queue app, virtual queueing, online appointments as an optional module, and third-party integrations. Its mobile queue instructions describe login, QR/NFC scanning at a service location, choosing a service, then receiving a token and queue alerts. These general product features do not prove that any particular Maldivian customer tenant offers each feature to Haluvi Queue.

Astech Maldives' published portfolio identifies QueueBee installations at:

- Dhamanaveshi (Ministry of Health), including mobile token issue, live queue status and an API for website integration.
- Kulhudhuffushi Regional Hospital.
- Maldives Inland Revenue Authority.
- Bank of Maldives (seven sites).
- G.Dh Thinadhoo Regional Hospital / Dr. Abdul Samad Memorial Hospital.
- Ministry of Housing and Urban Development.

The Astech page describes the Dhamanaveshi API as website integration. The reviewed public QueueBee and Astech material does not include developer documentation, public credentials, terms for a third-party national app, a list of tenants available through one credential, or API pricing. The implementation therefore makes no QueueBee API calls and does not infer shared tenant access from the installation list. No API purchase or paid service has been enabled.

Sources: [QueueBee product site](https://www.queuebee.com.my/), [QueueBee mobile queue instructions](https://mail.queuebee.com.my/solution/mobileq.html), [Astech QueueBee projects](https://www.astechmaldives.com/brands/queuebee), [Dhamanaveshi system description](https://www.astechmaldives.com/projects/queue-management-system-for-dhamanaveshi).

## Provider findings

| Provider | Evidence and actual public function | Haluvi Queue decision |
| --- | --- | --- |
| ADK Hospital | `/duty-schedule` publishes doctor, department, consultation hours, room and sometimes a token value. The site uses `GET /api/duty-roster?date=YYYY-MM-DD`. `/token-status` uses `GET /api/token-rooms`, `/api/calling-status`, and `/api/token-queues`; the site refreshes queue feeds every 15 seconds. Appointment requests are by phone/email; a schedule is not appointment availability. These are public same-origin feeds used by the official web pages, not a documented or guaranteed third-party API. | Native date-selectable duty roster/search and live consultation/service queue board. The app sends only GET requests and reports current tokens as published; no personal position is inferred. No appointment or token write operation. |
| Hulhumalé Hospital | `/queue` publishes doctor and service queues, including a priority-patient legend. | Native read-only public queue board. No appointment or personal check-in endpoint verified. |
| Alif Alif Atoll Hospital | `/queue` loads `GET /queue.php?json=1`, a live JSON feed of rooms, doctor/service, current token, exact waiting-token IDs, count and average minutes per token. The page refreshes automatically and its own tracker matches a supplied token against `now` and the explicit `queue` arrays. Its separate personal tracker asks for an ID card; its services page says tokens are taken at reception. | Native live board and local-only tracker for an existing token. Position is based on exact membership/order in the provider's waiting list; estimates use the provider's average-per-token value. No ID card is collected or submitted, and the app does not issue tokens or check in. |
| Kulhudhuffushi Regional Hospital | `/live-queue` publishes the doctor/room currently consulting, current token and waiting count where available. The site links to the KFaas patient portal. | Read public queue only. KFaas login, appointments and records are excluded. |
| Care Trust Clinic | `/queue` states it shows current serving numbers by room and updates itself. The queue page says tokens are issued at reception. Online appointment requests require an account and reception confirmation. | Read public queue only. No appointment request is represented as a confirmed booking. |
| Ungoofaaru Regional Hospital | Public queue pages show service and consultation queue data and an SMS lookup number. `DocDuty.aspx` publishes a roster. `TokenPanel.aspx` is a live token-issue form, and the page says an ID card or passport can have only one active token. | Haluvi Queue links to the provider's official token form with a warning; the user enters identity and phone details on that provider page. The app does not submit, store, or claim confirmation of an issued token. A temporary 503 is surfaced as a source error. |
| Dr. Abdul Samad Memorial Hospital | `/duty-schedule` offers date, doctor and specialty search with duty schedules. Astech documents a QueueBee installation in Thinadhoo. | Read published schedule. QueueBee installation alone does not authorize personal queue integration. |
| Maldives Immigration | `/token-queue` publishes passport-service queue status, last called, waiting count and average processing time. The page directs customers to QueueBee for token issue/tracking. | Read public board; do not create a token. |
| MIRA | `/Token` directs users to download the MIRA app or QueueBee for counter tokens. MIRA's published material says those apps can show queue order and alerts. | Link to official token instructions. No third-party queue API or public status-feed contract was verified. |
| Bank of Maldives | Current `/online-queue-tokens` page says BML no longer issues QueueBee tokens. Some bank services are appointment-based through its own portal. | Link to current official status and appointment portal. Do not use historic QueueBee install reports as evidence that token service remains active. |
| Dhamanaveshi | Astech's installation description says its QueueBee setup supports website/mobile token issue, live waiting information, and an API for website integration. Public API docs, credentials and direct third-party terms were not found. | Link to Ministry service information. Do not call guessed APIs or assume a website API authorizes a native third-party app. |
| Tree Top Hospital | Official pages publish doctor listings and direct appointments/telemedicine to its Guest Portal or MyTTH app. | Link to provider's official routes. No public third-party booking API was verified. |
| IGMH | ePortal describes clinical records and appointments behind verified eFaas sign-in. The public page exposes surveys/complaints without login; it does not publish a third-party clinical API. | Link to official portal; no eFaas automation or patient records. |
| Noonu Atoll Hospital | `/doctor-duty-roster` can show “schedule updating soon.” The hospital site explicitly warns that some schedule and other content may be demonstration/testing data. | Excluded from live duty/queue results until the hospital verifies data. Keep only official contact/home information. |
| Ministry of Health HEMS | `/establishments` is a live registry of licensed facilities, with status, owner, location, license, contacts and professionals. It is not a booking or queue source. | Directory link only in this release; do not present registry records as current appointment availability. |
| Senahiya | HEMS lists the establishment; the existing SenToken app is a separate service. No public third-party API was verified. | No queue integration claimed. |
| Ooredoo and other QueueBee sites | Astech documents some QueueBee installations; Ooredoo material found during research is historical. Current third-party terms, tenant API docs, pricing and public status endpoints were not verified. | Do not display Get Token, Check In or Track Token as Haluvi Queue actions. Request provider authorization before adding an adapter. |

## Current native data access and tracking design

- Provider adapters declare their supported capabilities, authentication requirement, and foreground/background refresh intervals. The registry currently supplies separate ADK and AAAH adapters. Appointment booking, provider token issuance, and check-in remain false for both adapters; the URH token form is opened externally and is not treated as an in-app issuance integration.
- `PublicServiceRepository` fetches configured HTTPS pages; `LiveProviderRepository` fetches the reviewed ADK and AAAH same-origin JSON GET feeds. It uses host allowlists, rejects redirects, caps JSON at 1 MB, uses bounded timeouts, and sends no cookies or form fields.
- The ADK roster supports date selection and local search. Its schedule time is presented as a published shift, not confirmed physical availability.
- ADK and AAAH queue screens refresh every 15 seconds while open when the user's automatic-refresh setting is enabled. Updates change existing text nodes in place to avoid moving TalkBack focus. Live network polling stops when the screen is no longer visible. Token status haptics are optional and off by default.
- Optional background alerts for locally saved AAAH tokens use Android WorkManager, direct device-to-provider HTTPS reads, and a 15-minute minimum periodic interval. The first check can alert when a saved token is already next or being served; later alerts only fire when the provider's exact queue feed changes that status. A recent foreground check suppresses a duplicate notification because the live screen already announced the change. Android may delay or defer background checks, especially under battery restrictions or without network. Android 13 and newer requires the user's notification permission. This is best-effort background polling, not provider push delivery or an instant-alert guarantee.
- AAAH tracker stores only the normalized token number in local preferences. It can track multiple local token entries. The position is calculated from the provider's exact queue array; missing tokens show “not listed,” never a guessed position. The tracker stops short of the provider's separate ID-card lookup and does not issue or check in tokens.
- The native screens show provider source/update time where available and the local fetch time. A feed is marked stale when its source timestamp is old; stale information is not labelled live.
- Other provider pages remain native read-only text extraction or official links. No appointment form, check-in, or token issue operation is exposed as working functionality.
- On failure, only the last successful in-memory response can be shown, clearly marked as potentially out of date. Cached data is never labelled live.
- There is no token-number subtraction, guessed write endpoint, unattended form submission, or CAPTCHA/OTP bypass. Foreground queue polling and optional background token checks use provider GET feeds only.
- Websites can change their structure. Each provider adapter needs validation against provider-owned documentation before expanding beyond read-only pages.

Android behavior references: [WorkManager periodic work timing](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) and [Android 13 notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission).

## Authorization needed for future features

For appointment booking, token issue, cancellation, rescheduling, patient check-in, identity-backed provider tracking, and background queue notifications, obtain each provider's written integration permission, documented API/workflow, authentication/test credentials and non-production test tenant. Confirm data retention, rate limits, costs, and whether a single contract covers multiple branches/organizations. Until then, those provider-side operations stay absent from Haluvi Queue's user-facing controls. Local tracking of an already-issued AAAH token against the public queue feed is implemented separately and does not require patient identity.

Live clinical or public-service submissions must never be used as test traffic. Validate with provider sandbox data or a provider-supplied test environment, then conduct device and screen-reader testing using non-production accounts.
