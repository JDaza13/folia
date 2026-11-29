package app.folia.testing

import android.graphics.Bitmap
import android.graphics.Color
import app.folia.core.model.PHOTO_JPEG_QUALITY
import app.folia.core.model.PHOTO_MAX_EDGE
import app.folia.data.photos.PhotoStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.io.ByteArrayOutputStream
import kotlin.math.abs

/** A [width]×[height] image of one [color]. */
fun solidImage(color: Int, width: Int, height: Int): Bitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

/** The same image as the plain JPEG bytes a stored photo holds. */
fun solidJpeg(color: Int, width: Int, height: Int): ByteArray = ByteArrayOutputStream().use { out ->
    solidImage(color, width, height).compress(Bitmap.CompressFormat.JPEG, PHOTO_JPEG_QUALITY, out)
    out.toByteArray()
}

/** Asserts that [fileName] decrypts to a [width]×[height] image of [color] (give or take JPEG). */
suspend fun PhotoStore.assertImage(fileName: String, color: Int, width: Int, height: Int) {
    val image = load(fileName, PHOTO_MAX_EDGE)
    assertNotNull("photo $fileName decrypts", image)
    assertEquals(width, image!!.width)
    assertEquals(height, image.height)
    val pixel = image.getPixel(width / 2, height / 2)
    val channels = listOf<(Int) -> Int>({ Color.red(it) }, { Color.green(it) }, { Color.blue(it) })
    val close = channels.all { channel -> abs(channel(pixel) - channel(color)) <= 12 }
    assertTrue("photo $fileName keeps its colors (JPEG)", close)
}
