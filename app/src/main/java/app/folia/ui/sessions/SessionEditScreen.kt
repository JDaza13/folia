package app.folia.ui.sessions

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.FollowUpPreset
import app.folia.core.model.PhotoStage
import app.folia.core.model.Service
import app.folia.core.model.SessionContent
import app.folia.core.model.SessionService
import app.folia.core.model.StoredPhoto
import app.folia.core.model.followUpDate
import app.folia.core.model.sessionCanBeSaved
import app.folia.core.model.sessionHasContent
import app.folia.core.model.toggle
import app.folia.core.model.withCustom
import app.folia.core.security.AccessPolicy
import app.folia.core.security.Permission
import app.folia.core.session.SessionManager
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.PersonRepository
import app.folia.data.repository.ServiceRepository
import app.folia.data.repository.SessionRepository
import app.folia.ui.common.SectionHeader
import app.folia.ui.people.rememberDateFormatter
import app.folia.ui.photos.EncryptedImage
import app.folia.ui.photos.PhotoViewer
import app.folia.ui.photos.SavingPhotosIndicator
import app.folia.ui.photos.ViewerPhoto
import app.folia.ui.photos.rememberPhotoSources
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

/** A photo on the editor's strip. [id] is null for a photo not yet saved to the session. */
data class EditorPhoto(val fileName: String, val id: Long?, val stage: PhotoStage = PhotoStage.NONE)

@HiltViewModel
class SessionEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val sessions: SessionRepository,
    people: PersonRepository,
    catalog: ServiceRepository,
    private val signIn: SessionManager,
    private val policy: AccessPolicy,
    private val photoStore: PhotoStore,
) : ViewModel() {
    val personId: Long = checkNotNull(savedState.get<Long>("personId"))
    private val sessionId: Long = savedState.get<Long>("sessionId") ?: 0L
    val startWithCamera: Boolean = savedState.get<Boolean>("camera") ?: false

    /** Active catalog entries, in catalog order. */
    val catalog: StateFlow<List<Service>> = catalog.observeAll().map { all -> all.filter { it.active } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    var loaded by mutableStateOf(false); private set
    /** True while creating a session: changes autosave into the author's draft. */
    var isDraftMode by mutableStateOf(true); private set
    var resumedDraftAt by mutableStateOf<Long?>(null); private set
    var personName by mutableStateOf(""); private set
    var occurredAt by mutableStateOf(System.currentTimeMillis()); private set
    var services by mutableStateOf<List<SessionService>>(emptyList()); private set
    var observations by mutableStateOf(""); private set
    var followUpOn by mutableStateOf<LocalDate?>(null); private set
    val photos = mutableStateListOf<EditorPhoto>()
    var savingPhotos by mutableIntStateOf(0); private set
    var emptyError by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    val authorName: String = signIn.currentEmployee?.name.orEmpty()

    private var draftId: Long? = null
    private val draftLock = Mutex()
    private var autosave: Job? = null
    private var original: SessionContent? = null
    private var originalStages: Map<Long, PhotoStage> = emptyMap()
    private val pendingAdded = mutableListOf<StoredPhoto>()
    private val removedIds = mutableListOf<Long>()

    private val _closed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val closed: SharedFlow<Unit> = _closed.asSharedFlow()

    init {
        viewModelScope.launch {
            personName = people.get(personId)?.fullName.orEmpty()
            val existing = if (sessionId != 0L) sessions.get(sessionId) else sessions.findMyDraft(personId)
            when {
                existing == null && sessionId != 0L -> { _closed.emit(Unit); return@launch }
                existing == null -> Unit
                existing.isDraft -> {
                    draftId = existing.id
                    if (sessionId == 0L) resumedDraftAt = existing.updatedAt
                }
                else -> isDraftMode = false
            }
            existing?.let { s ->
                occurredAt = s.occurredAt; services = s.services; observations = s.observations; followUpOn = s.followUpOn
                photos.addAll(s.photos.map { EditorPhoto(it.fileName, it.id, it.stage) })
                original = content()
                originalStages = s.photos.associate { it.id to it.stage }
            }
            loaded = true
        }
    }

    private fun content() = SessionContent(occurredAt, services, observations, followUpOn)

    val canDelete: Boolean get() = !isDraftMode && policy.can(signIn.currentEmployee, Permission.DELETE_RECORDS)

    /** Something worth keeping was entered (drafts) or changed (saved sessions). */
    val hasChanges: Boolean
        get() = if (isDraftMode) sessionHasContent(services, observations, photos.size)
        else original != content() || pendingAdded.isNotEmpty() || removedIds.isNotEmpty() || stageChanges().isNotEmpty()

    private fun stageChanges(): Map<Long, PhotoStage> =
        photos.mapNotNull { p -> p.id?.takeIf { originalStages[it] != p.stage }?.let { it to p.stage } }.toMap()

    private fun changed(block: () -> Unit) { block(); emptyError = false; scheduleAutosave() }

    fun toggleService(service: Service) = changed { services = services.toggle(service) }
    fun addCustomService(name: String) = changed { services = services.withCustom(name, catalog.value) }
    fun removeService(service: SessionService) = changed { services = services - service }
    fun onObservationsChange(v: String) = changed { observations = v }
    fun onOccurredAtChange(v: Long) = changed { occurredAt = v }
    fun setFollowUp(date: LocalDate?) = changed { followUpOn = date }
    fun setFollowUp(preset: FollowUpPreset) = setFollowUp(followUpDate(sessionDate, preset))

    val sessionDate: LocalDate get() = occurredAt.toLocal().toLocalDate()

    fun captured(bitmap: android.graphics.Bitmap, rotation: Int) = addPhoto { photoStore.importCapture(bitmap, rotation) }
    fun picked(uris: List<android.net.Uri>) = uris.forEach { uri -> addPhoto { photoStore.importUri(uri) } }

    private fun addPhoto(store: suspend () -> StoredPhoto) {
        savingPhotos++
        emptyError = false
        viewModelScope.launch {
            runCatching { store() }.onSuccess { stored ->
                if (isDraftMode) {
                    val id = ensureDraft()
                    val photo = id?.let { sessions.addPhoto(it, personId, stored) }
                    if (photo != null) photos += EditorPhoto(photo.fileName, photo.id) else photoStore.discard(stored.fileName)
                } else {
                    pendingAdded += stored
                    photos += EditorPhoto(stored.fileName, null)
                }
            }
            savingPhotos--
        }
    }

    /** Cycles the photo's before/after mark. Drafts save it right away; edits on Save. */
    fun cycleStage(p: EditorPhoto) {
        val index = photos.indexOfFirst { it.fileName == p.fileName }
        if (index < 0) return
        val next = photos[index].copy(stage = photos[index].stage.next())
        photos[index] = next
        if (isDraftMode && next.id != null) viewModelScope.launch { sessions.setPhotoStage(next.id, next.stage) }
    }

    fun removePhoto(p: EditorPhoto) {
        photos.removeAll { it.fileName == p.fileName }
        viewModelScope.launch {
            when {
                isDraftMode && p.id != null -> sessions.removePhoto(p.id)
                p.id == null -> { pendingAdded.removeAll { it.fileName == p.fileName }; photoStore.discard(p.fileName) }
                else -> removedIds += p.id
            }
        }
    }

    fun save() {
        if (busy || !loaded) return
        if (!sessionCanBeSaved(services, observations)) { emptyError = true; return }
        val permission = if (isDraftMode) Permission.CREATE_RECORDS else Permission.EDIT_RECORDS
        if (!policy.can(signIn.currentEmployee, permission)) return
        busy = true
        autosave?.cancel()
        viewModelScope.launch {
            val ok = if (isDraftMode) {
                ensureDraft()?.let { sessions.publishDraft(it, content()) } ?: false
            } else {
                val stages = photos.associate { it.fileName to it.stage }
                val added = pendingAdded.map { it to (stages[it.fileName] ?: PhotoStage.NONE) }
                sessions.saveEdit(sessionId, content(), added, stageChanges(), removedIds.toList())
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
            if (isDraftMode) draftId?.let { sessions.discardDraft(it) }
            _closed.emit(Unit)
        }
    }

    /** Leave and keep the draft for later (only the author will see it). */
    fun keepDraft() {
        autosave?.cancel()
        viewModelScope.launch {
            ensureDraft()?.let { sessions.updateDraft(it, content()) }
            _closed.emit(Unit)
        }
    }

    fun delete() {
        if (!canDelete) return
        viewModelScope.launch { if (sessions.delete(sessionId)) _closed.emit(Unit) }
    }

    private fun scheduleAutosave() {
        if (!isDraftMode || !loaded) return
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(AUTOSAVE_MS)
            if (!sessionHasContent(services, observations, photos.size)) return@launch
            ensureDraft()?.let { sessions.updateDraft(it, content()) }
        }
    }

    private suspend fun ensureDraft(): Long? = draftLock.withLock {
        draftId ?: sessions.createDraft(personId, content())?.also { draftId = it }
    }

    override fun onCleared() {
        // Unsaved photos added while editing a saved session are not kept.
        pendingAdded.forEach { photoStore.discard(it.fileName) }
    }

    private companion object {
        const val AUTOSAVE_MS = 400L
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SessionEditScreen(onClose: () -> Unit, vm: SessionEditViewModel = hiltViewModel()) {
    var askLeave by rememberSaveable { mutableStateOf(false) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var pickFollowUp by rememberSaveable { mutableStateOf(false) }
    var askOther by rememberSaveable { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    val sources = rememberPhotoSources(onCaptured = vm::captured, onPicked = vm::picked)
    val catalog by vm.catalog.collectAsStateWithLifecycle()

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
                        Text(stringResource(if (vm.isDraftMode) R.string.session_new else R.string.session_edit))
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
                            stringResource(R.string.session_draft_resumed, formatDateTime(at)),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PickerField(
                        label = stringResource(R.string.session_date),
                        value = rememberDateFormatter().format(vm.sessionDate),
                        icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                        onClick = { pickDate = true },
                        modifier = Modifier.weight(1f),
                    )
                    PickerField(
                        label = stringResource(R.string.session_time),
                        value = timeFormatter().format(vm.occurredAt.toLocal().toLocalTime()),
                        icon = { Icon(Icons.Filled.AccessTime, contentDescription = null) },
                        onClick = { pickTime = true },
                        modifier = Modifier.weight(1f),
                    )
                }

                SectionHeader(stringResource(R.string.session_services))
                ServicePicker(
                    catalog = catalog,
                    selected = vm.services,
                    onToggle = vm::toggleService,
                    onRemove = vm::removeService,
                    onOther = { askOther = true },
                )

                OutlinedTextField(
                    value = vm.observations,
                    onValueChange = vm::onObservationsChange,
                    label = { Text(stringResource(R.string.session_observations)) },
                    minLines = 4,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )

                SectionHeader(stringResource(R.string.session_photos))
                if (vm.photos.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(vm.photos, key = { it.fileName }) { p ->
                            EditorPhotoTile(
                                photo = p,
                                onOpen = { viewing = p.fileName },
                                onRemove = { vm.removePhoto(p) },
                                onCycleStage = { vm.cycleStage(p) },
                            )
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

                SectionHeader(stringResource(R.string.session_follow_up))
                FollowUpPicker(
                    sessionDate = vm.sessionDate,
                    value = vm.followUpOn,
                    onPreset = vm::setFollowUp,
                    onClear = { vm.setFollowUp(null as LocalDate?) },
                    onPick = { pickFollowUp = true },
                )

                if (vm.emptyError) {
                    Text(stringResource(R.string.session_error_empty), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    stringResource(R.string.session_by, vm.authorName) + "\n" +
                        stringResource(if (vm.isDraftMode) R.string.session_hint_draft else R.string.session_hint_exact),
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
                title = { Text(stringResource(R.string.session_leave_draft_title)) },
                text = { Text(stringResource(R.string.session_leave_draft_body)) },
                confirmButton = { TextButton(onClick = { askLeave = false; vm.keepDraft() }) { Text(stringResource(R.string.session_keep_draft)) } },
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
            title = { Text(stringResource(R.string.session_delete_title)) },
            text = { Text(stringResource(R.string.session_delete_body)) },
            confirmButton = {
                TextButton(onClick = { askDelete = false; vm.delete() }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (askOther) OtherServiceDialog(onDismiss = { askOther = false }) { vm.addCustomService(it); askOther = false }
    if (pickDate) SessionDatePicker(vm.occurredAt, onDismiss = { pickDate = false }) { vm.onOccurredAtChange(it); pickDate = false }
    if (pickTime) SessionTimePicker(vm.occurredAt, onDismiss = { pickTime = false }) { vm.onOccurredAtChange(it); pickTime = false }
    if (pickFollowUp) {
        FollowUpDatePicker(vm.followUpOn ?: vm.sessionDate.plusDays(1), notBefore = vm.sessionDate, onDismiss = { pickFollowUp = false }) {
            vm.setFollowUp(it); pickFollowUp = false
        }
    }
    viewing?.let { file ->
        val strip = vm.photos.toList()
        PhotoViewer(
            photos = strip.map { p -> ViewerPhoto(p.fileName, badge = { m -> StageBadge(p.stage, m) }) },
            startIndex = strip.indexOfFirst { it.fileName == file }.coerceAtLeast(0),
            actionLabel = null,
            onAction = {},
            onDismiss = { viewing = null },
        )
    }
}

/**
 * Catalog services as toggle chips, in catalog order. Selected services that are not in the
 * active catalog (one-offs, or entries deactivated since) show first, as removable chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServicePicker(
    catalog: List<Service>,
    selected: List<SessionService>,
    onToggle: (Service) -> Unit,
    onRemove: (SessionService) -> Unit,
    onOther: () -> Unit,
) {
    val activeIds = catalog.map { it.id }.toSet()
    val extra = selected.filter { it.serviceId == null || it.serviceId !in activeIds }
    val selectedIds = selected.mapNotNull { it.serviceId }.toSet()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        extra.forEach { s ->
            InputChip(
                selected = true,
                onClick = { onRemove(s) },
                label = { Text(s.name) },
                trailingIcon = {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.session_service_remove, s.name), modifier = Modifier.size(18.dp))
                },
            )
        }
        catalog.forEach { service ->
            FilterChip(selected = service.id in selectedIds, onClick = { onToggle(service) }, label = { Text(service.name) })
        }
        AssistChip(
            onClick = onOther,
            label = { Text(stringResource(R.string.session_service_other)) },
            leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
        )
    }
    if (catalog.isEmpty()) {
        Text(
            stringResource(R.string.session_services_no_catalog),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FollowUpPicker(
    sessionDate: LocalDate,
    value: LocalDate?,
    onPreset: (FollowUpPreset) -> Unit,
    onClear: () -> Unit,
    onPick: () -> Unit,
) {
    val presetLabels = listOf(
        FollowUpPreset.ONE_WEEK to R.string.session_follow_up_week,
        FollowUpPreset.FIFTEEN_DAYS to R.string.session_follow_up_15_days,
        FollowUpPreset.ONE_MONTH to R.string.session_follow_up_month,
        FollowUpPreset.THREE_MONTHS to R.string.session_follow_up_3_months,
    )
    val matched = presetLabels.firstOrNull { (p, _) -> value == followUpDate(sessionDate, p) }?.first
    val formatter = rememberDateFormatter()
    val customLabel = value?.takeIf { matched == null }?.let(formatter::format)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(selected = value == null, onClick = onClear, label = { Text(stringResource(R.string.session_follow_up_none)) })
        presetLabels.forEach { (preset, label) ->
            FilterChip(selected = matched == preset, onClick = { onPreset(preset) }, label = { Text(stringResource(label)) })
        }
        FilterChip(
            selected = customLabel != null,
            onClick = onPick,
            leadingIcon = { Icon(Icons.Filled.Event, contentDescription = null, modifier = Modifier.size(18.dp)) },
            label = { Text(customLabel ?: stringResource(R.string.session_follow_up_pick)) },
        )
    }
    if (value != null) {
        Text(
            stringResource(R.string.session_follow_up_on, formatter.format(value)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun EditorPhotoTile(photo: EditorPhoto, onOpen: () -> Unit, onRemove: () -> Unit, onCycleStage: () -> Unit) {
    Box {
        EncryptedImage(
            photo.fileName,
            Modifier.size(112.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpen),
            maxEdge = 360,
            contentDescription = stringResource(R.string.photo_open),
        )
        IconButton(
            onClick = onRemove,
            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).clip(CircleShape),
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
        StageBadge(
            stage = photo.stage,
            showUnset = true,
            onClick = onCycleStage,
            modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
        )
    }
}

/** "Before" / "After" label on a photo. With [onClick] it cycles; unset shows a hint when [showUnset]. */
@Composable
fun StageBadge(stage: PhotoStage, modifier: Modifier = Modifier, showUnset: Boolean = false, onClick: (() -> Unit)? = null) {
    if (stage == PhotoStage.NONE && !showUnset) return
    val label = when (stage) {
        PhotoStage.BEFORE -> stringResource(R.string.photo_stage_before)
        PhotoStage.AFTER -> stringResource(R.string.photo_stage_after)
        PhotoStage.NONE -> stringResource(R.string.photo_stage_set)
    }
    // Before = neutral dark, after = brand color, so the two read apart in every theme.
    val (color, content) = when (stage) {
        PhotoStage.NONE -> Color.Black.copy(alpha = 0.55f) to Color.White
        PhotoStage.BEFORE -> MaterialTheme.colorScheme.inverseSurface to MaterialTheme.colorScheme.inverseOnSurface
        PhotoStage.AFTER -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
    }
    Surface(
        color = color,
        contentColor = content,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier.clip(RoundedCornerShape(6.dp)).let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp).widthIn(max = 96.dp),
        )
    }
}

@Composable
private fun OtherServiceDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.session_service_other_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.session_service_other_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onAdd(name) }),
            )
        },
        confirmButton = { TextButton(onClick = { onAdd(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.action_add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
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
private fun SessionDatePicker(current: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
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

/** Follow-up dates are after the session (usually in the future). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FollowUpDatePicker(current: LocalDate, notBefore: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val minUtc = notBefore.plusDays(1).toEpochDay() * DAY_MS
    val state = rememberDatePickerState(
        initialSelectedDateMillis = current.toEpochDay() * DAY_MS,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= minUtc
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPicked(LocalDate.ofEpochDay(Math.floorDiv(it, DAY_MS))) } ?: onDismiss()
            }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) { DatePicker(state = state) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SessionTimePicker(current: Long, onDismiss: () -> Unit, onPicked: (Long) -> Unit) {
    val local = current.toLocal()
    // Follow the device's 12/24-hour setting, like the system clock.
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    val state = rememberTimePickerState(initialHour = local.hour, initialMinute = local.minute, is24Hour = is24Hour)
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

/** Short time in the UI language, 12- or 24-hour as the device clock is set (same rule as the time picker). */
@Composable
fun timeFormatter(): DateTimeFormatter {
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(LocalContext.current)
    return remember(locale, is24Hour) { timeFormatter(locale, is24Hour) }
}

/** "20:41" / "8:41 PM" (en), "20:41" / "8:41 p. m." (es): the locale's own pattern for that hour cycle. */
fun timeFormatter(locale: Locale, is24Hour: Boolean): DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hma"), locale)

/** "28 nov 2026, 9:30 a. m." in the UI language. */
@Composable
fun formatDateTime(epochMillis: Long): String {
    val dt = epochMillis.toLocal()
    return "${rememberDateFormatter().format(dt.toLocalDate())} · ${timeFormatter().format(dt.toLocalTime())}"
}

private const val DAY_MS = 86_400_000L
