# Haluvi Queue

Native Kotlin Android app for accessible access to publicly published hospital duty schedules and queue boards in the Maldives.

**Package:** `mv.haluvi.queue`\
**Release workflow:** `.github/workflows/build-release.yml`\
**Update client:** shared Haluvi App Updates SDK.

## What this app does

- Reads public provider pages and provider website JSON feeds over HTTPS, then presents them in native Android screens.
- Provides a native date-selectable ADK doctor roster with doctor, department, and room search.
- Provides direct live queue boards for ADK Hospital and Alif Alif Atoll Hospital.
- Lets users save an already-issued Alif Alif Atoll Hospital token locally and track it against the hospital's exact live queue list. Queue position is never inferred by subtracting token numbers.
- Refreshes supported live boards every 15 seconds while their screen is open, preserving the current accessibility focus.
- Shows provider update time when supplied and the app's last fetch time.
- Supports organization search, favorites, recent organization, and manual refresh.
- Lets users enable or disable foreground live refresh and optional token status haptics.
- Offers opt-in background alerts for saved Alif Alif Atoll Hospital tokens using on-device periodic work.
- Provides a clearly explained link to Ungoofaaru Regional Hospital's official token-issue form; identity details are entered only on the hospital's website.
- Refuses non-HTTPS, non-allowlisted, or off-domain redirects.
- Does not collect patient details, national ID numbers, passwords, cookies, appointment data, or medical records.

Live information retrieval and local tracking are implemented, but provider-side write operations are not. The app does **not** book or cancel appointments, issue tokens, or check patients in. The Alif Alif tracker reports a personal queue position only when that exact token appears in the hospital's published waiting-token list. Queue number subtraction is never used. Saving/removing a token changes only local app storage and never cancels a provider token.

## Public information sources

| Organization | Public source included | Information surfaced | Limits |
| --- | --- | --- | --- |
| ADK Hospital | [Duty schedule](https://www.adkhospital.mv/duty-schedule), [token status](https://www.adkhospital.mv/token-status) | Published doctor schedule and consultation/service queue board | Duty times can change; the hospital calls its displayed schedule token numbers approximate. No personal token tracking. |
| Hulhumalé Hospital | [Queue board](https://hmh.gov.mv/queue) | Doctor and service queue boards, including published priority categories | Public board only. |
| Alif Alif Atoll Hospital | [Live queue](https://aaah.gov.mv/queue) | Queue board and doctor availability published on the page | Personal token lookup may ask for an ID card; the app does not collect or submit it. |
| Kulhudhuffushi Regional Hospital | [Consultation live queue](https://krh.gov.mv/live-queue) | Current room/doctor/token and waiting count where published | Patient portal and KFaas are not accessed. |
| Care Trust Clinic | [Live queue](https://caretrust.mv/queue) | Room-by-room current serving number and doctor information where published | Tokens are issued at reception; online appointment requests require the clinic's account and confirmation. |
| Ungoofaaru Regional Hospital | [Duty page](https://q.urh.gov.mv/DocDuty.aspx), [queue page](https://q.urh.gov.mv/), [official token form](https://q.urh.gov.mv/TokenPanel.aspx) | Public schedule and queue pages plus a direct link to the official token form | The form asks for ID/passport and phone number, which the user enters on the hospital's site. Haluvi Queue does not submit or receive the token request. Temporary service errors are shown as errors, never cached as live. |
| Dr. Abdul Samad Memorial Hospital | [Duty schedule](https://asmh.gov.mv/duty-schedule) | Published duty schedule | No public appointment or queue interface was confirmed. |
| Maldives Immigration | [Token queue](https://www.immigration.gov.mv/token-queue) | Public passport-service queue status and published wait information | The agency directs users to QueueBee to obtain and track a personal token. |
| MIRA | [Token information](https://www.mira.gov.mv/Token) | Official directions to token service through the MIRA app or QueueBee | No public third-party token API was verified. |
| Bank of Maldives | [Online queue token status](https://www.bankofmaldives.com.mv/online-queue-tokens) | Current official guidance and links for appointment-based services | BML says it no longer issues QueueBee tokens. Haluvi Queue does not book appointments. |
| Dhamanaveshi | [Ministry of Health service information](https://health.gov.mv/en/departments/dhamanaveshi) | Public service information | A QueueBee website API is documented by the installer, but no public third-party developer access was found. |
| Tree Top Hospital | [Official hospital site](https://www.treetophospital.com/) | Doctor directory and official appointment routes | Bookings and telemedicine use Tree Top's own portal or MyTTH app. No public third-party API was verified. |
| IGMH | [ePortal](https://eportal.igmh.gov.mv/) | Official portal link and access information | Clinical services require verified eFaas; the app does not access records or appointments. |
| Maldives health establishments | [Ministry of Health directory](https://hems.health.gov.mv/establishments) | Official directory link | Directory data is not live appointment or queue availability. |
| Noonu Atoll Hospital | [Official website](https://nah.gov.mv/) | Official contact and hospital information | The site warns that some schedule and site content may be demonstration/testing data. Its roster and queue are excluded from live results until the hospital confirms them. |

The exact available page content can change. A successful page fetch means the server returned public HTML; it does not certify that the provider's operational data is current. The app displays a fetch time and the source so users can verify it.

See [provider capability research](docs/PROVIDER_CAPABILITIES.md) for integration evidence and limitations.

## QueueBee research boundary

QueueBee's vendor and Astech Maldives describe mobile tokens, real-time tracking, and third-party/API integration. Astech says Dhamanaveshi has an API for **website integration**. The reviewed sources do not publish an open developer API, credentials, terms for a third-party nationwide client, or a public integration price. Documented installations therefore do not imply Haluvi Queue is authorized to join those tenants. The app does not call guessed QueueBee endpoints or submit tokens.

## Build and release

The debug workflow builds on pushes to `main`. The signed release workflow is manual and follows the Haluvi release pattern: monotonic version-code allocation, permanent-key secrets, required pinned certificate fingerprint, unit tests and lint, signature verification, standardized `Haluvi Queue vVersion` release title and APK asset name. The shared updater verifies package, version, SHA-256, signer and the current approval manifest before installation. Publishing an APK release does not automatically approve it for Haluvi's central update distribution.

Required repository Actions secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_PASSWORD`, `ANDROID_KEY_ALIAS`. Required repository Actions variable: `ANDROID_SIGNING_CERT_SHA256` for the same permanent key. Do not commit signing material or passwords.

## Accessibility

Screens use native Android controls with headings, labeled organization search, large touch targets, predictable main-menu/back actions, and no embedded web page in the primary flow. Interface text is English. Public page text is presented in its original form and language. Manual TalkBack/Jieshuo+ validation is still required on an Android device.
