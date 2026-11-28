package app.folia.core.model

/**
 * One entry in a person's history. Title and body are stored exactly as typed.
 *
 * A [NoteStatus.DRAFT] belongs to its author only: it is what an unfinished note becomes when
 * the app locks, and only that employee sees or resumes it.
 */
data class Note(
    val id: Long,
    val personId: Long,
    /** When it happened (epoch millis); defaults to "now" but staff can change it. */
    val occurredAt: Long,
    val title: String,
    val body: String,
    val status: NoteStatus,
    val photos: List<Photo>,
    val createdAt: Long,
    val updatedAt: Long,
    /** The author. */
    val createdBy: Long?,
    val updatedBy: Long?,
) {
    val isDraft: Boolean get() = status == NoteStatus.DRAFT
}

enum class NoteStatus { DRAFT, FINAL }

/** A photo on a note. The image itself is an encrypted file named [fileName]. */
data class Photo(
    val id: Long,
    val noteId: Long,
    val personId: Long,
    val fileName: String,
    val takenAt: Long,
    val width: Int,
    val height: Int,
    val takenBy: Long?,
)

/** A photo already encrypted on disk but not yet saved to a note (or an avatar). */
data class StoredPhoto(val fileName: String, val width: Int, val height: Int, val takenAt: Long)

/** A note can be saved when it says something: a title, a body or at least one photo. */
fun noteHasContent(title: String, body: String, photoCount: Int): Boolean =
    title.isNotBlank() || body.isNotBlank() || photoCount > 0

/**
 * Size to scale an image to so its long edge is at most [maxEdge] px (never upscales).
 * Photos are kept around 2000 px so backups stay manageable.
 */
fun scaledSize(width: Int, height: Int, maxEdge: Int = PHOTO_MAX_EDGE): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val longEdge = maxOf(width, height)
    if (longEdge <= maxEdge) return width to height
    val ratio = maxEdge.toDouble() / longEdge
    return maxOf(1, Math.round(width * ratio).toInt()) to maxOf(1, Math.round(height * ratio).toInt())
}

/** Largest power-of-two sample size that still leaves the long edge >= [target]. */
fun sampleSizeFor(width: Int, height: Int, target: Int): Int {
    var sample = 1
    val longEdge = maxOf(width, height)
    while (longEdge / (sample * 2) >= target) sample *= 2
    return sample
}

const val PHOTO_MAX_EDGE = 2000
const val PHOTO_JPEG_QUALITY = 85
