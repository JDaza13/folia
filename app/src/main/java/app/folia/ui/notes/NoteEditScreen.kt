package app.folia.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.StoredPhoto
import app.folia.core.model.noteHasContent
import app.folia.core.security.AccessPolicy
import app.folia.core.security.Permission
import app.folia.core.session.SessionManager
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.NoteRepository
import app.folia.data.repository.PersonRepository
import app.folia.ui.photos.EncryptedImage
import app.folia.ui.photos.SavingPhotosIndicator
import app.folia.ui.photos.rememberPhotoSources
import app.folia.ui.common.SectionHeader
import app.folia.ui.people.rememberDateFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject

/** A photo on the editor's strip. [id] is null for a photo not yet saved to the note. */
data class EditorPhoto(val fileName: String, val id: Long?)

@HiltViewModel
class NoteEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val notes: NoteRepository,
    people: PersonRepository,
    private val session: SessionManager,
    private val policy: AccessPolicy,
    private val photoStore: PhotoStore,
) : ViewModel() {
    val personId: Long = checkNotNull(savedState.get<Long>("personId"))
    private val noteId: Long = savedState.get<Long>("noteId") ?: 0L
    val startWithCamera: Boolean = savedState.get<Boolean>("camera") ?: false

    var loaded by mutableStateOf(false); private set
    /** True while creating a note: changes autosave into the author's draft. */
    var isDraftMode by mutableStateOf(true); private set
    var resumedDraftAt by mutableStateOf<Long?>(null); private set
    var personName by mutableStateOf(""); private set
    var occurredAt by mutableStateOf(System.currentTimeMillis()); private set
    var title by mutableStateOf(""); private set
    var body by mutableStateOf(""); private set
    val photos = mutableStateListOf<EditorPhoto>()
    var savingPhotos by mutableIntStateOf(0); private set
    var emptyError by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    val authorName: String = session.currentEmployee?.name.orEmpty()

    private var draftId: Long? = null
    private val draftLock = Mutex()
    private var autosave: Job? = null
    private var original: Triple<Long, String, String>? = null
    private val pendingAdded = mutableListOf<StoredPhoto>()
    private val removedIds = mutableListOf<Long>()

    private val _closed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val closed: SharedFlow<Unit> = _closed.asSharedFlow()

    init {
        viewModelScope.launch {
            personName = people.get(personId)?.fullName.orEmpty()
            val existing = if (noteId != 0L) notes.get(noteId) else notes.findMyDraft(personId)
            when {
                existing == null && noteId != 0L -> { _closed.emit(Unit); return@launch }
                existing == null -> Unit
                existing.isDraft -> {
                    draftId = existing.id
                    if (noteId == 0L) resumedDraftAt = existing.updatedAt
                }
                else -> isDraftMode = false
            }
            existing?.let { n ->
                occurredAt = n.occurredAt; title = n.title; body = n.body
                photos.addAll(n.photos.map { EditorPhoto(it.fileName, it.id) })
                original = Triple(n.occurredAt, n.title, n.body)
            }
            loaded = true
        }
    }

    val canDelete: Boolean get() = !isDraftMode && policy.can(session.currentEmployee, Permission.DELETE_RECORDS)

    /** Something worth keeping was entered (drafts) or changed (saved notes). */
    val hasChanges: Boolean
        get() = if (isDraftMode) noteHasContent(title, body, photos.size)
        else original != Triple(occurredAt, title, body) || pendingAdded.isNotEmpty() || removedIds.isNotEmpty()

    fun onTitleChange(v: String) { title = v; emptyError = false; scheduleAutosave() }
    fun onBodyChange(v: String) { body = v; emptyError = false; scheduleAutosave() }
    fun onOccurredAtChange(v: Long) { occurredAt = v; scheduleAutosave() }

    fun captured(bitmap: android.graphics.Bitmap, rotation: Int) = addPhoto { photoStore.importCapture(bitmap, rotation) }
    fun picked(uris: List<android.net.Uri>) = uris.forEach { uri -> addPhoto { photoStore.importUri(uri) } }

    private fun addPhoto(store: suspend () -> StoredPhoto) {
        savingPhotos++
        emptyError = false
        viewModelScope.launch {
            runCatching { store() }.onSuccess { stored ->
                if (isDraftMode) {
                    val id = ensureDraft()
                    val photo = id?.let { notes.addPhoto(it, personId, stored) }
                    if (photo != null) photos += EditorPhoto(photo.fileName, photo.id) else photoStore.discard(stored.fileName)
                } else {
                    pendingAdded += stored
                    photos += EditorPhoto(stored.fileName, null)
                }
            }
            savingPhotos--
        }
    }

    fun removePhoto(p: EditorPhoto) {
        photos.remove(p)
        viewModelScope.launch {
            when {
                isDraftMode && p.id != null -> notes.removePhoto(p.id)
                p.id == null -> { pendingAdded.removeAll { it.fileName == p.fileName }; photoStore.discard(p.fileName) }
                else -> removedIds += p.id
            }
        }
    }

    fun save() {
        if (busy || !loaded) return
        if (!noteHasContent(title, body, photos.size)) { emptyError = true; return }
        val permission = if (isDraftMode) Permission.CREATE_RECORDS else Permission.EDIT_RECORDS
        if (!policy.can(session.currentEmployee, permission)) return
        busy = true
        autosave?.cancel()
        viewModelScope.launch {
            val ok = if (isDraftMode) {
                ensureDraft()?.let { notes.publishDraft(it, occurredAt, title, body) } ?: false
            } else {
                notes.saveEdit(noteId, occurredAt, title, body, pendingAdded.toList(), removedIds.toList())
                    .also { if (it) pendingAdded.clear() }
            }
            busy = false
            if (ok) _closed.emit(Unit)
        }
    }

    /** Leave without saving: a draft is thrown away, an edit is abandoned. */
    fun discard() {
        autosave?.cancel()
        viewModelScope.launch {
            if (isDraftMode) draftId?.let { notes.discardDraft(it) }
            _closed.emit(Unit)
        }
    }

    /** Leave and keep the draft for later (only the author will see it). */
    fun keepDraft() {
        autosave?.cancel()
        viewModelScope.launch {
            ensureDraft()?.let { notes.updateDraft(it, occurredAt, title, body) }
            _closed.emit(Unit)
        }
    }

    fun delete() {
        if (!canDelete) return
        viewModelScope.launch { if (notes.delete(noteId)) _closed.emit(Unit) }
    }

    private fun scheduleAutosave() {
        if (!isDraftMode || !loaded) return
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(AUTOSAVE_MS)
            if (!noteHasContent(title, body, photos.size)) return@launch
            ensureDraft()?.let { notes.updateDraft(it, occurredAt, title, body) }
        }
    }

    private suspend fun ensureDraft(): Long? = draftLock.withLock {
        draftId ?: notes.createDraft(personId, occurredAt, title, body)?.also { draftId = it }
    }

    override fun onCleared() {
        // Unsaved photos added while editing a saved note are not kept.
        pendingAdded.forEach { photoStore.discard(it.fileName) }
    }

    private companion object {
        const val AUTOSAVE_MS = 400L
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditScreen(onClose: () -> Unit, vm: NoteEditViewModel = hiltViewModel()) {
    var askLeave by rememberSaveable { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    val sources = rememberPhotoSources(onCaptured = vm::captured, onPicked = vm::picked)

    LaunchedEffect(Unit) { vm.closed.collect { onClose() } }
    // From the timeline's camera button: open the camera right away (once).
    var cameraStarted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.loaded) {
        if (vm.loaded && vm.startWithCamera && !cameraStarted) { cameraStarted = true; sources.takePhoto() }
    }

    val requestClose = { if (vm.hasChanges) askLeave = true else vm.discard() }
    BackHandler(enabled = vm.loaded) { requestClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(if (vm.isDraftMode) R.string.note_new else R.string.note_edit))
                        if (vm.personName.isNotEmpty()) {
                            Text(vm.personName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                    }
                },
                actions = {
                    if (vm.canDelete) {
                        IconButton(onClick = { askDelete = true }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                        }
                    }
                    TextButton(onClick = vm::save, enabled = vm.loaded && !vm.busy && vm.savingPhotos == 0) {
                        Text(stringResource(R.string.action_save))
                    }
                },
            )
        },
    ) { padding ->
        if (!vm.loaded) return@Scaffold
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                vm.resumedDraftAt?.let { at ->
                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
                        Text(
                            stringResource(R.string.note_draft_resumed, formatDateTime(at)),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PickerField(
                        label = stringResource(R.string.note_date),
                        value = rememberDateFormatter().format(vm.occurredAt.toLocal().toLocalDate()),
                        icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                        onClick = { pickDate = true },
                        modifier = Modifier.weight(1f),
                    )
                    PickerField(
                        label = stringResource(R.string.note_time),
                        value = timeFormatter().format(vm.occurredAt.toLocal().toLocalTime()),
                        icon = { Icon(Icons.Filled.AccessTime, contentDescription = null) },
                        onClick = { pickTime = true },
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    value = vm.title,
                    onValueChange = vm::onTitleChange,
                    label = { Text(stringResource(R.string.note_title)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = vm.body,
                    onValueChange = vm::onBodyChange,
                    label = { Text(stringResource(R.string.note_body)) },
                    minLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionHeader(stringResource(R.string.note_photos))
                if (vm.photos.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(vm.photos, key = { it.fileName }) { p ->
                            Box {
                                EncryptedImage(
                                    p.fileName,
                                    Modifier.size(112.dp).clip(RoundedCornerShape(12.dp)).clickable { viewing = p.fileName },
                                    maxEdge = 360,
                                    contentDescription = stringResource(R.string.photo_open),
                                )
                                IconButton(
                                    onClick = { vm.removePhoto(p) },
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp)
                                        .clip(CircleShape),
                                ) {
                                    Surface(color = Color.Black.copy(alpha = 0.6f), shape = CircleShape) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = stringResource(R.string.photo_remove),
                                            tint = Color.White,
                                            modifier = Modifier.padding(4.dp).size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                SavingPhotosIndicator(vm.savingPhotos)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalButton(onClick = sources::takePhoto, modifier = Modifier.weight(1f).height(56.dp)) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = null)
                        Text(stringResource(R.string.photo_take), modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = sources::pickImage, modifier = Modifier.weight(1f).height(56.dp)) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                        Text(stringResource(R.string.photo_pick), modifier = Modifier.padding(start = 8.dp))
                    }
                }

                if (vm.emptyError) {
                    Text(stringResource(R.string.note_error_empty), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    stringResource(R.string.note_by, vm.authorName) + "\n" +
                        stringResource(if (vm.isDraftMode) R.string.note_hint_draft else R.string.note_hint_exact),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (askLeave) {
        if (vm.isDraftMode) {
            AlertDialog(
                onDismissRequest = { askLeave = false },
                title = { Text(stringResource(R.string.note_leave_draft_title)) },
                text = { Text(stringResource(R.string.note_leave_draft_body)) },
                confirmButton = { TextButton(onClick = { askLeave = false; vm.keepDraft() }) { Text(stringResource(R.string.note_keep_draft)) } },
                dismissButton = { TextButton(onClick = { askLeave = false; vm.discard() }) { Text(stringResource(R.string.action_discard)) } },
            )
        } else {
            AlertDialog(
                onDismissRequest = { askLeave = false },
                title = { Text(stringResource(R.string.person_discard_title)) },
                text = { Text(stringResource(R.string.person_discard_body)) },
                confirmButton = { TextButton(onClick = { askLeave = false; vm.discard() }) { Text(stringResource(R.string.action_discard)) } },
                dismissButton = { TextButton(onClick = { askLeave = false }) { Text(stringResource(R.string.action_keep_editing)) } },
            )
        }
    }
    if (askDelete) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text(stringResource(R.string.note_delete_title)) },
            text = { Text(stringResource(R.string.note_delete_body)) },
            confirmButton = {
                TextButton(onClick = { askDelete = false; vm.delete() }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (pickDate) NoteDatePicker(vm.occurredAt, onDismiss = { pickDate = false }) { vm.onOccurredAtChange(it); pickDate = false }
    if (pickTime) NoteTimePicker(vm.occurredAt, onDismiss = { pickTime = false }) { vm.onOccurredAtChange(it); pickTime = false }
    viewing?.let { file ->
        app.folia.ui.photos.PhotoViewer(file, caption = null, actionLabel = null, onAction = {}, onDismiss = { viewing = null })
    }
}

/** Read-only field that opens a picker on tap. */
@Composable
private fun PickerField(label: String, value: String, icon: @Composable () -> Unit, onClick: () -> Unit, modifier: Modifier) {
    val interaction = remember { MutableInteractionSource() }
    LaunchedEffect(interaction) {
        interaction.interactions.collect { if (it is PressInteraction.Release) onClick() }
    }
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        trailingIcon = icon,
        singleLine = true,
        interactionSource = interaction,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteDatePicker(current: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
    val local = current.toLocal()
    val todayUtc = LocalDate.now().toEpochDay() * DAY_MS
    val state = rememberDatePickerState(
        initialSelectedDateMillis = local.toLocalDate().toEpochDay() * DAY_MS,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { ms ->
                    val date = LocalDate.ofEpochDay(Math.floorDiv(ms, DAY_MS))
                    onPicked(LocalDateTime.of(date, local.toLocalTime()).toMillis())
                } ?: onDismiss()
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteTimePicker(current: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
    val local = current.toLocal()
    val state = rememberTimePickerState(initialHour = local.hour, initialMinute = local.minute, is24Hour = false)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = {
                onPicked(LocalDateTime.of(local.toLocalDate(), LocalTime.of(state.hour, state.minute)).toMillis())
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

private fun Long.toLocal(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
private fun LocalDateTime.toMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

@Composable
fun timeFormatter(): DateTimeFormatter {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
}

/** "28 nov 2026, 9:30 a. m." in the UI language. */
@Composable
fun formatDateTime(epochMillis: Long): String {
    val dt = epochMillis.toLocal()
    return "${rememberDateFormatter().format(dt.toLocalDate())} · ${timeFormatter().format(dt.toLocalTime())}"
}

private const val DAY_MS = 86_400_000L
