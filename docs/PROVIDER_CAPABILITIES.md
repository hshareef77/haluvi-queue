# Haluvi Queue provider capability research

Research snapshot: 30 November 2026. Public pages were checked over HTTPS. This is an integration assessment, not provider authorization. Only public read-only pages are used by the app.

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
| ADK Hospital | `/duty-schedule` publishes doctor, department, consultation hours, room and sometimes a token value. Its page warns that token numbers are approximate/current-day only and duty times can change. `/token-status` describes consultation and service queue status. Appointment requests are by phone/email; a schedule is not appointment availability. | Native read-only page retrieval for duty and queue information. No token issue or personal position calculation. |
| Hulhumalé Hospital | `/queue` publishes doctor and service queues, including a priority-patient legend. | Native read-only public queue board. No appointment or personal check-in endpoint verified. |
| Alif Alif Atoll Hospital | `/queue` describes current tokens, doctors/rooms, waiting count and wait information, and includes a personal “Track my token” flow that asks for an ID card. Its services page says tokens are taken at reception. | Read public board. Do not collect or submit ID-card data; do not issue tokens. |
| Kulhudhuffushi Regional Hospital | `/live-queue` publishes the doctor/room currently consulting, current token and waiting count where available. The site links to the KFaas patient portal. | Read public queue only. KFaas login, appointments and records are excluded. |
| Care Trust Clinic | `/queue` states it shows current serving numbers by room and updates itself. The queue page says tokens are issued at reception. Online appointment requests require an account and reception confirmation. | Read public queue only. No appointment request is represented as a confirmed booking. |
| Ungoofaaru Regional Hospital | Public queue pages show service and consultation queue data and an SMS lookup number. `DocDuty.aspx` publishes a roster. `TokenPanel.aspx` is a live token-issue form, and the page says an ID card or passport can have only one active token. | Read only when pages respond. Never issue a live token or submit identity data. A temporary 503 is surfaced as a source error. |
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

## Data access design

- `PublicServiceRepository` fetches only configured HTTPS URLs, rejects off-allowlist redirects, caps responses at 1.5 MB, uses a 20-second timeout and does not send cookies or form fields.
- The native screen displays extracted public page text, its source URL and the app's fetch time. It does not claim that fetch time is the provider's own update time.
- On failure, only the last successful in-memory response can be shown, clearly marked as potentially out of date. Cached data is never labelled live.
- There is no personal token subtraction, guessed API endpoint, unattended form submission, CAPTCHA/OTP bypass, or background scraping.
- Websites can change their structure. Each provider adapter needs validation against provider-owned documentation before expanding beyond read-only pages.

## Authorization needed for future features

For appointment booking, token issue, cancellation, rescheduling, patient check-in, personal token tracking and queue notifications, obtain each provider's written integration permission and API documentation, authentication/test credentials and non-production test tenant. Confirm data retention, rate limits, costs, and whether a single contract covers multiple branches/organizations. Until then, those operations stay absent from Haluvi Queue's user-facing controls.

Live clinical or public-service submissions must never be used as test traffic. Validate with provider sandbox data or a provider-supplied test environment, then conduct device and screen-reader testing using non-production accounts.
