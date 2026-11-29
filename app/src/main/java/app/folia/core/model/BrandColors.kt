package app.folia.core.model

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The colors of one look, as ARGB ints (pure Kotlin so it can be unit-tested). Built from a
 * single main color picked by the business; see [brandPalette].
 */
data class BrandPalette(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    /** Window and screen background. */
    val ground: Int,
    /** Cards. */
    val surface: Int,
    val ink: Int,
    val muted: Int,
    val outline: Int,
)

/** Main colors offered as one-tap swatches. The first four have hand-tuned palettes. */
object BrandSwatches {
    const val TEAL = 0xFF0F766E.toInt()
    const val ROSE = 0xFFA8435E.toInt()
    const val SLATE = 0xFF334155.toInt()
    const val FOREST = 0xFF3F6B3A.toInt()
    val ALL = listOf(
        TEAL, ROSE, SLATE, FOREST,
        0xFF1D4ED8.toInt(), // blue
        0xFF6D28D9.toInt(), // violet
        0xFFB45309.toInt(), // amber
        0xFF9F1239.toInt(), // wine
    )
    const val DEFAULT = TEAL
}

/**
 * Derives a full light or dark palette from [seed], keeping its hue: accents are toned so
 * text on them, and they on the background, keep at least 4.5:1 contrast; neutrals get a
 * faint tint of the hue. Any color the business picks gives a readable app.
 */
fun brandPalette(seed: Int, dark: Boolean): BrandPalette {
    val (h, s, _) = toHsl(seed)
    val accentS = s.coerceIn(0.12f, 0.85f)
    val containerS = min(accentS, 0.45f)
    val neutralS = (s * 0.25f).coerceIn(0.04f, 0.18f)
    return if (!dark) {
        val ground = hsl(h, neutralS, 0.97f)
        val white = 0xFFFFFFFF.toInt()
        val primary = toneUntil(h, accentS, start = min(toHsl(seed).third, 0.42f).coerceAtLeast(0.22f), step = -0.02f) {
            contrast(it, white) >= 4.5 && contrast(it, ground) >= 4.5
        }
        val container = hsl(h, containerS, 0.92f)
        BrandPalette(
            primary = primary,
            onPrimary = white,
            primaryContainer = container,
            onPrimaryContainer = toneUntil(h, accentS, start = 0.24f, step = -0.02f) { contrast(it, container) >= 4.5 },
            ground = ground,
            surface = white,
            ink = hsl(h, neutralS * 1.2f, 0.12f),
            muted = toneUntil(h, neutralS, start = 0.40f, step = -0.02f) { contrast(it, ground) >= 4.5 },
            outline = hsl(h, neutralS, 0.85f),
        )
    } else {
        val ground = hsl(h, neutralS, 0.075f)
        val primary = toneUntil(h, accentS, start = 0.70f, step = 0.02f) { contrast(it, ground) >= 4.5 }
        val container = hsl(h, containerS, 0.24f)
        BrandPalette(
            primary = primary,
            onPrimary = toneUntil(h, accentS, start = 0.16f, step = -0.02f) { contrast(it, primary) >= 4.5 },
            primaryContainer = container,
            onPrimaryContainer = toneUntil(h, accentS, start = 0.86f, step = 0.02f) { contrast(it, container) >= 4.5 },
            ground = ground,
            surface = hsl(h, neutralS, 0.115f),
            ink = hsl(h, neutralS, 0.90f),
            muted = toneUntil(h, neutralS, start = 0.66f, step = 0.02f) { contrast(it, ground) >= 4.5 },
            outline = hsl(h, neutralS, 0.24f),
        )
    }
}

/** Moves lightness from [start] by [step] until [ok] (or the end of the range). */
private inline fun toneUntil(h: Float, s: Float, start: Float, step: Float, ok: (Int) -> Boolean): Int {
    var l = start
    while (l in 0f..1f) {
        val c = hsl(h, s, l)
        if (ok(c)) return c
        l += step
    }
    return hsl(h, s, l.coerceIn(0f, 1f))
}

/** WCAG contrast ratio between two opaque colors (1..21). */
fun contrast(a: Int, b: Int): Double {
    val la = luminance(a)
    val lb = luminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

private fun luminance(c: Int): Double {
    fun ch(v: Int): Double {
        val x = v / 255.0
        return if (x <= 0.03928) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)
}

/** Hue (0..360), saturation and lightness (0..1) of an ARGB color. */
fun toHsl(c: Int): Triple<Float, Float, Float> {
    val r = ((c shr 16) and 0xFF) / 255f
    val g = ((c shr 8) and 0xFF) / 255f
    val b = (c and 0xFF) / 255f
    val mx = max(r, max(g, b))
    val mn = min(r, min(g, b))
    val l = (mx + mn) / 2f
    val d = mx - mn
    if (d == 0f) return Triple(0f, 0f, l)
    val s = d / (1f - abs(2f * l - 1f))
    val h = when (mx) {
        r -> 60f * (((g - b) / d) % 6f)
        g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }
    return Triple((h + 360f) % 360f, s.coerceIn(0f, 1f), l)
}

/** Opaque ARGB color from hue (0..360), saturation and lightness (0..1). */
fun hsl(h: Float, s: Float, l: Float): Int {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun ch(v: Float) = ((v + m) * 255f).roundToInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
}

/** "#0F766E" for display and typing. */
fun toHex(c: Int): String = "#%06X".format(c and 0xFFFFFF)

/** Parses "#0F766E" or "0f766e"; null if it isn't a 6-digit hex color. */
fun parseHex(text: String): Int? {
    val t = text.trim().removePrefix("#")
    if (t.length != 6 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return (0xFF shl 24) or t.toInt(16)
}
