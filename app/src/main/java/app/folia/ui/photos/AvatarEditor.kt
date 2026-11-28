package app.folia.ui.photos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.folia.R
import app.folia.core.model.StoredPhoto
import app.folia.ui.common.InitialsAvatar
import kotlinx.coroutines.launch

/**
 * Profile picture row for the employee and person forms. New pictures are encrypted right
 * away; [onChange] gets the stored photo (or null when removed). The caller decides what to
 * do with files that end up unused.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AvatarEditor(
    photoFile: String?,
    initials: String,
    colorIndex: Int,
    onChange: (StoredPhoto?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val store = LocalPhotoStore.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableIntStateOf(0) }
    val sources = rememberPhotoSources(
        onCaptured = { bmp, rotation ->
            saving++
            scope.launch { runCatching { store.importCapture(bmp, rotation) }.onSuccess(onChange); saving-- }
        },
        onPicked = { uris ->
            saving++
            scope.launch { runCatching { store.importUri(uris.first()) }.onSuccess(onChange); saving-- }
        },
        multiple = false,
    )
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        InitialsAvatar(initials.ifBlank { "?" }, colorIndex, 72.dp, photoFile = photoFile)
        Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.photo_profile), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = sources::takePhoto) {
                    Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.photo_take), modifier = Modifier.padding(start = 6.dp))
                }
                OutlinedButton(onClick = sources::pickImage) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.photo_pick), modifier = Modifier.padding(start = 6.dp))
                }
                if (photoFile != null) {
                    TextButton(onClick = { onChange(null) }) {
                        Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.photo_remove), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            SavingPhotosIndicator(saving)
        }
    }
}
