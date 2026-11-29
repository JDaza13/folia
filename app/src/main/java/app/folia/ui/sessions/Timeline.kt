package app.folia.ui.sessions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import app.folia.core.model.ServiceSession
import app.folia.core.model.Photo
import app.folia.ui.photos.EncryptedImage
import app.folia.ui.photos.PhotoViewer
import app.folia.ui.photos.ViewerPhoto
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import app.folia.ui.people.rememberDateFormatter

/** The person's history: a vertical line with a dot per session, newest first. */
@Composable
fun Timeline(
    sessions: List<ServiceSession>,
    employeeNames: Map<Long, String>,
    onOpenSession: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var viewing by remember { mutableStateOf<Pair<Photo, ServiceSession>?>(null) }
    if (sessions.isEmpty()) {
        Empty(stringResource(R.string.session_timeline_empty), modifier)
        return
    }
    val lineColor = MaterialTheme.colorScheme.outline
    val dotColor = MaterialTheme.colorScheme.primary
    LazyColumn(
        contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        items(sessions, key = { it.id }) { session ->
            // Line and dot are drawn behind the row, so no intrinsic measurement is needed
            // (the card contains a lazy row of thumbnails).
            Row(
                Modifier.drawBehind {
                    val x = 14.dp.toPx()
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                    drawCircle(if (session.isDraft) lineColor else dotColor, radius = 6.dp.toPx(), center = Offset(x, 26.dp.toPx()))
                },
            ) {
                Spacer(Modifier.width(28.dp))
                SessionCard(
                    session = session,
                    employeeNames = employeeNames,
                    onClick = { onOpenSession(session.id) },
                    onPhoto = { viewing = it to session },
                    modifier = Modifier.weight(1f).padding(start = 4.dp, bottom = 12.dp),
                )
            }
        }
    }
    // Swipe through the photos of that session.
    viewing?.let { (photo, session) ->
        PhotoViewer(
            photos = session.photos.map { it.toViewer(session) },
            startIndex = session.photos.indexOf(photo).coerceAtLeast(0),
            actionLabel = stringResource(R.string.photo_view_session),
            onAction = { viewing = null; onOpenSession(session.id) },
            onDismiss = { viewing = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionCard(
    session: ServiceSession,
    employeeNames: Map<Long, String>,
    onClick: () -> Unit,
    onPhoto: (Photo) -> Unit,
    modifier: Modifier,
) {
    val author = session.createdBy?.let(employeeNames::get) ?: "—"
    val editor = session.updatedBy?.takeIf { it != session.createdBy }?.let(employeeNames::get)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        modifier = modifier.clip(CardDefaults.shape).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(
                    "${formatDateTime(session.occurredAt)} · $author",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (session.isDraft) {
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            stringResource(R.string.session_draft_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            if (session.services.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    session.services.forEach { ServiceTag(it.name) }
                }
            }
            if (session.observations.isNotBlank()) {
                Text(session.observations, style = MaterialTheme.typography.bodyMedium, maxLines = 8, overflow = TextOverflow.Ellipsis)
            }
            if (session.photos.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                    items(session.photos, key = { it.id }) { p ->
                        Box {
                            EncryptedImage(
                                p.fileName,
                                Modifier.size(88.dp).clip(RoundedCornerShape(10.dp)).clickable { onPhoto(p) },
                                maxEdge = 300,
                                contentDescription = stringResource(R.string.photo_open),
                            )
                            StageBadge(p.stage, Modifier.align(Alignment.BottomStart).padding(4.dp))
                        }
                    }
                }
            }
            session.followUpOn?.let { date ->
                Text(
                    stringResource(R.string.session_follow_up_on, rememberDateFormatter().format(date)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (editor != null) {
                Text(
                    stringResource(R.string.session_edited_by, editor),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A service name as a small tonal tag (timeline heading). */
@Composable
fun ServiceTag(name: String) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** Services joined for captions ("Peeling · Láser"), or null when there are none. */
fun ServiceSession.caption(): String? = serviceNames.joinToString(" · ").ifBlank { null }

/**
 * Every photo of the person grouped by month, with filter chips by service (when there is more
 * than one). Tapping opens the photo with a link to its session.
 */
@Composable
fun Gallery(photos: List<Photo>, sessions: List<ServiceSession>, onOpenSession: (Long) -> Unit, modifier: Modifier = Modifier) {
    var viewing by remember { mutableStateOf<Photo?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }
    if (photos.isEmpty()) {
        Empty(stringResource(R.string.photo_gallery_empty), modifier)
        return
    }
    val byId = remember(sessions) { sessions.associateBy { it.id } }
    val serviceFilters = remember(photos, byId) {
        photos.flatMap { byId[it.sessionId]?.serviceNames.orEmpty() }.distinct()
    }
    val shown = remember(photos, byId, filter) {
        val f = filter
        if (f == null) photos else photos.filter { f in byId[it.sessionId]?.serviceNames.orEmpty() }
    }
    val locale = LocalConfiguration.current.locales[0]
    val monthFormat = remember(locale) { DateTimeFormatter.ofPattern("LLLL yyyy", locale) }
    val zone = ZoneId.systemDefault()
    val groups = remember(shown) {
        shown.groupBy { YearMonth.from(Instant.ofEpochMilli(it.takenAt).atZone(zone)) }.toSortedMap(compareByDescending { it })
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 120.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        if (serviceFilters.size > 1) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text(stringResource(R.string.gallery_filter_all)) })
                    serviceFilters.forEach { name ->
                        FilterChip(selected = filter == name, onClick = { filter = if (filter == name) null else name }, label = { Text(name) })
                    }
                }
            }
        }
        groups.forEach { (month, list) ->
            item(span = { GridItemSpan(maxLineSpan) }, key = "h$month") {
                Text(
                    monthFormat.format(month).replaceFirstChar { it.titlecase(locale) },
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                )
            }
            items(list, key = { it.id }) { p ->
                Box {
                    EncryptedImage(
                        p.fileName,
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(8.dp)).clickable { viewing = p },
                        maxEdge = 400,
                        contentDescription = stringResource(R.string.photo_open),
                    )
                    StageBadge(p.stage, Modifier.align(Alignment.BottomStart).padding(6.dp))
                }
            }
        }
    }
    // Swipe through every photo currently shown (respecting the service filter), in grid order.
    viewing?.let { photo ->
        PhotoViewer(
            photos = shown.map { it.toViewer(byId[it.sessionId]) },
            startIndex = shown.indexOf(photo).coerceAtLeast(0),
            actionLabel = stringResource(R.string.photo_view_session),
            onAction = { i -> viewing = null; onOpenSession(shown[i].sessionId) },
            onDismiss = { viewing = null },
        )
    }
}

/** A carousel page: the session's services as caption, its date, and the before/after badge. */
@Composable
private fun Photo.toViewer(session: ServiceSession?): ViewerPhoto = ViewerPhoto(
    fileName = fileName,
    caption = session?.caption() ?: stringResource(R.string.session_untitled),
    subtitle = session?.let { formatDateTime(it.occurredAt) },
    badge = { m -> StageBadge(stage, m) },
)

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
