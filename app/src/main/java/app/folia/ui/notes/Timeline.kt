package app.folia.ui.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.folia.R
import app.folia.core.model.Note
import app.folia.core.model.Photo
import app.folia.ui.photos.EncryptedImage
import app.folia.ui.photos.PhotoViewer
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The person's history: a vertical line with a dot per note, newest first. */
@Composable
fun Timeline(
    notes: List<Note>,
    employeeNames: Map<Long, String>,
    onOpenNote: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var viewing by remember { mutableStateOf<Pair<Photo, Note>?>(null) }
    if (notes.isEmpty()) {
        Empty(stringResource(R.string.note_timeline_empty), modifier)
        return
    }
    val lineColor = MaterialTheme.colorScheme.outline
    val dotColor = MaterialTheme.colorScheme.primary
    LazyColumn(
        contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(notes, key = { it.id }) { note ->
            // Line and dot are drawn behind the row, so no intrinsic measurement is needed
            // (the card contains a lazy row of thumbnails).
            Row(
                Modifier.drawBehind {
                    val x = 14.dp.toPx()
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                    drawCircle(if (note.isDraft) lineColor else dotColor, radius = 6.dp.toPx(), center = Offset(x, 26.dp.toPx()))
                },
            ) {
                Spacer(Modifier.width(28.dp))
                NoteCard(
                    note = note,
                    employeeNames = employeeNames,
                    onClick = { onOpenNote(note.id) },
                    onPhoto = { viewing = it to note },
                    modifier = Modifier.weight(1f).padding(start = 4.dp, bottom = 12.dp),
                )
            }
        }
    }
    viewing?.let { (photo, note) ->
        PhotoViewer(
            fileName = photo.fileName,
            caption = note.title.ifBlank { null },
            actionLabel = stringResource(R.string.photo_view_note),
            onAction = { viewing = null; onOpenNote(note.id) },
            onDismiss = { viewing = null },
        )
    }
}

@Composable
private fun NoteCard(
    note: Note,
    employeeNames: Map<Long, String>,
    onClick: () -> Unit,
    onPhoto: (Photo) -> Unit,
    modifier: Modifier,
) {
    val author = note.createdBy?.let(employeeNames::get) ?: "—"
    val editor = note.updatedBy?.takeIf { it != note.createdBy }?.let(employeeNames::get)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        modifier = modifier.clip(CardDefaults.shape).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(
                    "${formatDateTime(note.occurredAt)} · $author",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (note.isDraft) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            stringResource(R.string.note_draft_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (note.title.isNotBlank()) {
                Text(note.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            if (note.body.isNotBlank()) {
                Text(note.body, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
            }
            if (note.photos.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    items(note.photos, key = { it.id }) { p ->
                        EncryptedImage(
                            p.fileName,
                            Modifier.size(88.dp).clip(RoundedCornerShape(10.dp)).clickable { onPhoto(p) },
                            maxEdge = 300,
                            contentDescription = stringResource(R.string.photo_open),
                        )
                    }
                }
            }
            if (editor != null) {
                Text(
                    stringResource(R.string.note_edited_by, editor),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Every photo of the person grouped by month; tapping opens it with a link to its note. */
@Composable
fun Gallery(photos: List<Photo>, notes: List<Note>, onOpenNote: (Long) -> Unit, modifier: Modifier = Modifier) {
    var viewing by remember { mutableStateOf<Photo?>(null) }
    if (photos.isEmpty()) {
        Empty(stringResource(R.string.photo_gallery_empty), modifier)
        return
    }
    val locale = LocalConfiguration.current.locales[0]
    val monthFormat = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    val zone = ZoneId.systemDefault()
    val groups = remember(photos) {
        photos.groupBy { YearMonth.from(Instant.ofEpochMilli(it.takenAt).atZone(zone)) }.toSortedMap(compareByDescending { it })
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 120.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        groups.forEach { (month, list) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "h$month") {
                Text(
                    monthFormat.format(month).replaceFirstChar { it.titlecase(locale) },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                )
            }
            items(list, key = { it.id }) { p ->
                EncryptedImage(
                    p.fileName,
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable { viewing = p },
                    maxEdge = 400,
                    contentDescription = stringResource(R.string.photo_open),
                )
            }
        }
    }
    viewing?.let { photo ->
        val note = notes.firstOrNull { it.id == photo.noteId }
        PhotoViewer(
            fileName = photo.fileName,
            caption = note?.title?.ifBlank { null },
            actionLabel = stringResource(R.string.photo_view_note),
            onAction = { viewing = null; onOpenNote(photo.noteId) },
            onDismiss = { viewing = null },
        )
    }
}

@Composable
private fun Empty(text: String, modifier: Modifier) {
    Box(modifier.fillMaxWidth().padding(32.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
