package app.folia.core.model

/** A photo in a session. The image itself is an encrypted file named [fileName]. */
data class Photo(
    val id: Long,
    val sessionId: Long,
    val personId: Long,
    val fileName: String,
    val takenAt: Long,
    val width: Int,
    val height: Int,
    val takenBy: Long?,
    val stage: PhotoStage = PhotoStage.NONE,
)

/** Before/after marking of a photo; one tap cycles NONE → BEFORE → AFTER → NONE. */
enum class PhotoStage {
    NONE, BEFORE, AFTER;

    fun next(): PhotoStage = entries[(ordinal + 1) % entries.size]
}

/** A photo already encrypted on disk but not yet saved to a session (or an avatar). */
data class StoredPhoto(val fileName: String, val width: Int, val height: Int, val takenAt: Long)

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
