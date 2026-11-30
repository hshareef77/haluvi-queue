package mv.haluvi.queue.data

data class Provider(
    val id: String,
    val name: String,
    val category: String,
    val cityOrAtoll: String,
    val dutyUrl: String? = null,
    val queueUrl: String? = null,
    val directoryUrl: String? = null,
    val publicServices: List<String>,
    val limitations: String,
    val tokenIssueUrl: String? = null
) {
    val primaryUrl: String get() = dutyUrl ?: queueUrl ?: directoryUrl.orEmpty()
    val hasDutySchedule: Boolean get() = dutyUrl != null
    val hasLiveQueue: Boolean get() = queueUrl != null
    val hasOfficialTokenIssueLink: Boolean get() = tokenIssueUrl != null
}

data class PublicPage(
    val provider: Provider,
    val url: String,
    val title: String,
    val lines: List<String>,
    val fetchedAtMillis: Long,
    val stale: Boolean = false
)

object Providers {
    val all: List<Provider> = listOf(
        Provider("adk", "ADK Hospital", "Hospital", "Malé", "https://www.adkhospital.mv/duty-schedule", "https://www.adkhospital.mv/token-status", "https://www.adkhospital.mv/", listOf("Doctor duty schedule", "Consultation and service queue boards"), "Public information only. Booking, cancellation, token issue and check-in require provider confirmation or authenticated systems."),
        Provider("hmh", "Hulhumalé Hospital", "Hospital", "Hulhumalé", queueUrl = "https://hmh.gov.mv/queue", directoryUrl = "https://hmh.gov.mv/", publicServices = listOf("Live doctor and service queue boards"), limitations = "Public queue information only. Priority flags are shown as published by the hospital; no personal queue position is inferred."),
        Provider("aaah", "Alif Alif Atoll Hospital", "Hospital", "Rasdhoo, Alif Alif Atoll", queueUrl = "https://aaah.gov.mv/queue", directoryUrl = "https://aaah.gov.mv/services", publicServices = listOf("Live queue board", "Doctor availability shown on the queue page"), limitations = "The official page provides a personal token-tracking workflow that may request an ID card. Haluvi Queue does not collect or submit that identifier in this release."),
        Provider("krh", "Kulhudhuffushi Regional Hospital", "Hospital", "Kulhudhuffushi", queueUrl = "https://krh.gov.mv/live-queue", directoryUrl = "https://krh.gov.mv/", publicServices = listOf("Consultation live queue", "Doctor and room currently serving", "Waiting count when published"), limitations = "Public live queue only. Patient portal and KFaas account services are not accessed."),
        Provider("caretrust", "Care Trust Clinic", "Clinic", "Hulhumalé", queueUrl = "https://caretrust.mv/queue", directoryUrl = "https://caretrust.mv/", publicServices = listOf("Live room-by-room queue", "Doctor and specialty when published"), limitations = "The clinic issues tokens at reception. Appointment requests require the clinic's own account and confirmation."),
        Provider("urh", "Ungoofaaru Regional Hospital", "Hospital", "Ungoofaaru, Raa Atoll", "https://q.urh.gov.mv/DocDuty.aspx", "https://q.urh.gov.mv/", "https://www.urh.gov.mv/", listOf("Duty schedule", "Public service and consultation queue board", "Official online token-issue form"), "The official token form asks for an ID card or passport number and phone number. Haluvi Queue does not collect or submit these details. Its form and live queue data are accessed only on the hospital's website.", tokenIssueUrl = "https://q.urh.gov.mv/TokenPanel.aspx"),
        Provider("nah", "Noonu Atoll Hospital", "Hospital", "Manadhoo, Noonu Atoll", null, null, "https://nah.gov.mv/", listOf("Official contact and hospital information"), "The hospital site states some schedule and other content may be demonstration/testing data. Its roster and queue are excluded from live results until the hospital confirms the data is real."),
        Provider("asmh", "Dr. Abdul Samad Memorial Hospital", "Hospital", "Thinadhoo, Gaafu Dhaalu Atoll", "https://asmh.gov.mv/duty-schedule", null, "https://asmh.gov.mv/", listOf("Doctor duty schedule"), "Public schedule only. QueueBee participation does not establish access to its token or account APIs."),
        Provider("immigration", "Maldives Immigration", "Public service", "Malé", null, "https://www.immigration.gov.mv/token-queue", "https://www.immigration.gov.mv/", listOf("Published passport-service queue status and waiting information"), "The official page directs customers to QueueBee for token creation and personal tracking. Haluvi Queue provides read-only public board information."),
        Provider("mira", "Maldives Inland Revenue Authority (MIRA)", "Public service", "Malé", null, null, "https://www.mira.gov.mv/Token", listOf("Official directions for token access through the MIRA app or QueueBee"), "MIRA's official page directs users to its app or QueueBee for tokens. No public third-party API or personal queue endpoint was verified."),
        Provider("bml", "Bank of Maldives (BML)", "Public service", "Maldives", null, null, "https://www.bankofmaldives.com.mv/online-queue-tokens", listOf("Current service guidance and official appointment portal links"), "BML states it no longer issues QueueBee tokens. Some services use the bank's own appointment portal; Haluvi Queue does not book those appointments."),
        Provider("dhamanaveshi", "Dhamanaveshi", "Public health service", "Malé", null, null, "https://health.gov.mv/en/departments/dhamanaveshi", listOf("Ministry of Health service information"), "Astech documents a QueueBee mobile and website system with an API for website integration, but public developer access and a direct public status endpoint were not verified."),
        Provider("treetop", "Tree Top Hospital", "Hospital", "Malé", null, null, "https://www.treetophospital.com/", listOf("Find doctors and official appointment routes through the hospital portal/app"), "The hospital directs appointment and telemedicine services through its own portal or MyTTH app. No public third-party booking API was verified."),
        Provider("igmh", "Indira Gandhi Memorial Hospital", "Hospital", "Malé", null, null, "https://eportal.igmh.gov.mv/", listOf("Public hospital information", "ePortal sign-in link"), "The clinical portal requires verified eFaas. No appointment, records, or queue information is accessed by Haluvi Queue."),
        Provider("senahiya", "Senahiya Hospital", "Hospital", "Malé", null, null, "https://hems.health.gov.mv/establishments", listOf("Registered establishment directory entry"), "The SenToken app is a separate provider service. No public integration interface was verified."),
        Provider("noonu_directory", "Maldives Health Establishments", "Directory", "All Maldives", null, null, "https://hems.health.gov.mv/establishments", listOf("Ministry of Health registered facility directory"), "Directory facts are not appointment or queue availability. Facility details come from the Ministry registry.")
    )

    fun byId(id: String): Provider? = all.firstOrNull { it.id == id }
}
