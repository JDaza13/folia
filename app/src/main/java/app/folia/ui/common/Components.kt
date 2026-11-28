package app.folia.ui.common

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import app.folia.R
import app.folia.core.model.Employee
import app.folia.ui.photos.EncryptedImage
import app.folia.ui.theme.SectionLabel
import app.folia.ui.theme.avatarColors

@Composable
fun EmployeeAvatar(employee: Employee, size: Dp, modifier: Modifier = Modifier) =
    InitialsAvatar(employee.initials, employee.colorIndex, size, modifier, employee.photoFile)

/**
 * Round avatar: the photo when there is one, otherwise initials on a color picked from the
 * shared avatar palette by [colorIndex].
 */
@Composable
fun InitialsAvatar(initials: String, colorIndex: Int, size: Dp, modifier: Modifier = Modifier, photoFile: String? = null) {
    if (photoFile != null) {
        EncryptedImage(photoFile, modifier.size(size).clip(CircleShape), maxEdge = (size.value * 3).toInt().coerceAtLeast(96))
        return
    }
    val (bg, fg) = avatarColors(colorIndex)
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials,
            color = fg,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.36f).sp,
        )
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = SectionLabel,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Language choice for the interface. Typed record text is never translated. */
enum class AppLanguage(val tag: String) { SYSTEM(""), EN("en"), ES("es") }

fun currentAppLanguage(): AppLanguage {
    val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    return when {
        tags.startsWith("es") -> AppLanguage.ES
        tags.startsWith("en") -> AppLanguage.EN
        else -> AppLanguage.SYSTEM
    }
}

/** Applies the language; AppCompat recreates the activity and remembers the choice. */
fun setAppLanguage(language: AppLanguage) {
    AppCompatDelegate.setApplicationLocales(
        if (language == AppLanguage.SYSTEM) LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(language.tag),
    )
}

@Composable
fun LanguageChips(includeSystem: Boolean, modifier: Modifier = Modifier) {
    val current = currentAppLanguage()
    val options = if (includeSystem) AppLanguage.entries else listOf(AppLanguage.EN, AppLanguage.ES)
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { language ->
            FilterChip(
                selected = current == language,
                onClick = { if (current != language) setAppLanguage(language) },
                label = {
                    Text(
                        when (language) {
                            AppLanguage.SYSTEM -> stringResource(R.string.language_system)
                            AppLanguage.EN -> stringResource(R.string.language_en)
                            AppLanguage.ES -> stringResource(R.string.language_es)
                        },
                    )
                },
            )
        }
    }
}
