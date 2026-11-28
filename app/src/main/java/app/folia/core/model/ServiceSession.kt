package app.folia.core.model

import java.time.LocalDate

/**
 * One entry of a person's history: what was done ([services]), what was observed, photos and an
 * optional follow-up. Called "Session" in the UI; the code name avoids any confusion with the
 * employee's sign-in ([app.folia.core.session.SessionManager]).
 *
 * A [SessionStatus.DRAFT] belongs to its author only: it is what an unfinished session record
 * becomes when the app locks, and only that employee sees or resumes it.
 */
data class ServiceSession(
    val id: Long,
    val personId: Long,
    /** When it happened (epoch millis); defaults to "now" but staff can change it. */
    val occurredAt: Long,
    val services: List<SessionService>,
    /** Free text, stored exactly as typed. */
    val observations: String,
    val followUpOn: LocalDate?,
    val status: SessionStatus,
    val photos: List<Photo>,
    val createdAt: Long,
    val updatedAt: Long,
    /** The employee who attended (the author). */
    val createdBy: Long?,
    val updatedBy: Long?,
) {
    val isDraft: Boolean get() = status == SessionStatus.DRAFT
    val serviceNames: List<String> get() = services.map { it.name }
}

enum class SessionStatus { DRAFT, FINAL }

/** An entry of the business's service catalog (e.g. "Facial cleansing"). Never deleted. */
data class Service(val id: Long, val name: String, val position: Int, val active: Boolean)

/**
 * A service done in a session: either from the catalog ([serviceId] set; [name] is the catalog's
 * current name) or a one-off typed by staff ([serviceId] null).
 */
data class SessionService(val serviceId: Long?, val name: String) {
    val isCustom: Boolean get() = serviceId == null
}

/** Adds the catalog [service], or removes it if it is already selected. Keeps selection order. */
fun List<SessionService>.toggle(service: Service): List<SessionService> =
    if (any { it.serviceId == service.id }) filterNot { it.serviceId == service.id }
    else this + SessionService(service.id, service.name)

/**
 * Adds a one-off service typed by staff. A name matching a catalog [catalog] entry (ignoring
 * case and accents) selects that entry instead; blanks and duplicates are ignored.
 */
fun List<SessionService>.withCustom(text: String, catalog: List<Service>): List<SessionService> {
    val name = text.trim()
    if (name.isEmpty()) return this
    val key = foldForSearch(name)
    if (any { foldForSearch(it.name) == key }) return this
    val match = catalog.firstOrNull { foldForSearch(it.name) == key }
    return this + SessionService(match?.id, match?.name ?: name)
}

/** A session draft is worth keeping when it has a service, observations or a photo. */
fun sessionHasContent(services: List<SessionService>, observations: String, photoCount: Int): Boolean =
    services.isNotEmpty() || observations.isNotBlank() || photoCount > 0

/** Saving needs at least one service or some observations (photos alone say too little). */
fun sessionCanBeSaved(services: List<SessionService>, observations: String): Boolean =
    services.isNotEmpty() || observations.isNotBlank()

/** Quick choices for the follow-up date, counted from the session's date. */
enum class FollowUpPreset { ONE_WEEK, FIFTEEN_DAYS, ONE_MONTH, THREE_MONTHS }

fun followUpDate(from: LocalDate, preset: FollowUpPreset): LocalDate = when (preset) {
    FollowUpPreset.ONE_WEEK -> from.plusWeeks(1)
    FollowUpPreset.FIFTEEN_DAYS -> from.plusDays(15)
    FollowUpPreset.ONE_MONTH -> from.plusMonths(1)
    FollowUpPreset.THREE_MONTHS -> from.plusMonths(3)
}

/** What the editor saves: everything about a session except its photos. */
data class SessionContent(
    val occurredAt: Long,
    val services: List<SessionService>,
    val observations: String,
    val followUpOn: LocalDate?,
)

/** Catalog names: trimmed, not blank, unique ignoring case and accents. */
fun validServiceName(name: String, catalog: List<Service>, exceptId: Long = 0): Boolean {
    val key = foldForSearch(name)
    return key.isNotEmpty() && catalog.none { it.id != exceptId && foldForSearch(it.name) == key }
}
