package app.folia.ui.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.ServiceSession
import app.folia.core.model.Person
import app.folia.core.model.Photo
import app.folia.core.security.AccessPolicy
import app.folia.core.security.Permission
import app.folia.core.session.SessionManager
import app.folia.data.repository.EmployeeRepository
import app.folia.data.repository.SessionRepository
import app.folia.data.repository.PersonRepository
import app.folia.ui.common.SectionHeader
import app.folia.ui.sessions.Gallery
import app.folia.ui.sessions.Timeline
import app.folia.ui.sessions.caption
import app.folia.ui.theme.LocalTerms
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

sealed interface ProfileState {
    data object Loading : ProfileState
    data object Missing : ProfileState
    /** [employeeNames] resolves created_by / updated_by (employees are never deleted). */
    data class Loaded(val person: Person, val employeeNames: Map<Long, String>) : ProfileState
}

@HiltViewModel
class PersonProfileViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val people: PersonRepository,
    employees: EmployeeRepository,
    sessions: SessionRepository,
    private val session: SessionManager,
    private val policy: AccessPolicy,
) : ViewModel() {
    val personId: Long = checkNotNull(savedState.get<Long>("id"))

    val state: StateFlow<ProfileState> = combine(people.observe(personId), employees.observeAll()) { p, all ->
        if (p == null) ProfileState.Missing else ProfileState.Loaded(p, all.associate { it.id to it.name })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileState.Loading)

    val timeline: StateFlow<List<ServiceSession>> = sessions.observeTimeline(personId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val photos: StateFlow<List<Photo>> = sessions.observePhotos(personId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var deleting by mutableStateOf(false); private set

    private val _deleted = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val deleted: SharedFlow<Long> = _deleted.asSharedFlow()

    fun canEdit() = policy.can(session.currentEmployee, Permission.EDIT_RECORDS)
    fun canDelete() = policy.can(session.currentEmployee, Permission.DELETE_RECORDS)
    fun canCreate() = policy.can(session.currentEmployee, Permission.CREATE_RECORDS)

    fun delete() {
        if (deleting || !canDelete()) return
        deleting = true
        viewModelScope.launch {
            if (people.delete(personId)) _deleted.emit(personId) else deleting = false
        }
    }
}

/** Header (with the pinned remark) + tabs Profile | Timeline | Gallery. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonProfileScreen(
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onDeleted: (Long) -> Unit,
    onNewSession: (personId: Long, camera: Boolean) -> Unit,
    onOpenSession: (personId: Long, sessionId: Long) -> Unit,
    vm: PersonProfileViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val timeline by vm.timeline.collectAsStateWithLifecycle()
    val photos by vm.photos.collectAsStateWithLifecycle()
    val terms = LocalTerms.current
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { vm.deleted.collect(onDeleted) }

    val loaded = state as? ProfileState.Loaded
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (loaded != null) {
                        if (vm.canEdit()) {
                            IconButton(onClick = { onEdit(vm.personId) }) {
                                Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                            }
                        }
                        if (vm.canDelete()) {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.home_menu))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_delete)) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                    onClick = { menuOpen = false; confirmDelete = true },
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (loaded != null && vm.canCreate()) {
                if (tab == 0) {
                    ExtendedFloatingActionButton(
                        onClick = { onNewSession(vm.personId, false) },
                        icon = { Icon(Icons.Filled.PostAdd, contentDescription = null) },
                        text = { Text(stringResource(R.string.session_new)) },
                    )
                } else {
                    FloatingActionButton(onClick = { onNewSession(vm.personId, true) }) {
                        Icon(Icons.Filled.PhotoCamera, contentDescription = stringResource(R.string.session_new_with_photo))
                    }
                }
            }
        },
    ) { padding ->
        when (val s = state) {
            ProfileState.Loading -> Unit
            ProfileState.Missing -> if (!vm.deleting) {
                Text(
                    stringResource(R.string.person_not_found, terms.personOne.lowercase()),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(padding).padding(32.dp),
                )
            }
            is ProfileState.Loaded -> Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                    Header(s.person)
                    s.person.pinnedRemark?.takeIf { it.isNotBlank() }?.let { PinnedRemark(it) }
                    val tabs = listOf(R.string.person_tab_profile, R.string.person_tab_timeline, R.string.person_tab_gallery)
                    PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                        tabs.forEachIndexed { i, label ->
                            Tab(selected = tab == i, onClick = { tab = i }, text = { Text(stringResource(label)) })
                        }
                    }
                    when (tab) {
                        0 -> ProfileTab(s.person, s.employeeNames, timeline.filterNot { it.isDraft })
                        1 -> Timeline(timeline, s.employeeNames, onOpenSession = { onOpenSession(vm.personId, it) })
                        else -> Gallery(photos, timeline, onOpenSession = { onOpenSession(vm.personId, it) })
                    }
                }
            }
        }
    }

    if (confirmDelete && loaded != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.person_delete_title, loaded.person.fullName)) },
            text = { Text(stringResource(R.string.person_delete_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.delete() }) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun Header(person: Person) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        PersonAvatar(person, size = 64.dp)
        Column(Modifier.padding(start = 16.dp)) {
            Text(person.fullName, style = MaterialTheme.typography.headlineSmall)
            Text(
                personSummary(person),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileTab(person: Person, employeeNames: Map<Long, String>, saved: List<ServiceSession>) {
    val formatter = rememberDateFormatter()
    val age = person.ageOn(LocalDate.now())
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
    ) {
        InfoCard {
            InfoRow(stringResource(R.string.person_id_number), idLabel(person))
            InfoRow(
                stringResource(R.string.person_birth_date),
                "${formatter.format(person.birthDate)} · ${pluralStringResource(R.plurals.person_age_years, age, age)}",
            )
            InfoRow(stringResource(R.string.person_gender), genderLabel(person.gender))
            InfoRow(stringResource(R.string.person_phone), person.phone)
            InfoRow(stringResource(R.string.person_blood_type), person.bloodType)
            InfoRow(stringResource(R.string.session_count_label), pluralStringResource(R.plurals.session_count, saved.size, saved.size))
            // Timeline order: newest first.
            val last = saved.firstOrNull()
            InfoRow(
                stringResource(R.string.session_last),
                last?.let { "${it.caption() ?: stringResource(R.string.session_untitled)} · ${formatter.format(it.occurredAt.toLocalDate())}" },
                last = true,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.person_allergies))
            if (person.allergies.isEmpty()) {
                Text(
                    stringResource(R.string.person_no_allergies),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    person.allergies.forEach { a ->
                        Surface(shape = RoundedCornerShape(8.dp), color = AllergyChipBackground) {
                            Text(
                                a,
                                color = AllergyChipText,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.person_emergency))
            InfoCard {
                InfoRow(stringResource(R.string.person_emergency_name), person.emergencyName)
                InfoRow(stringResource(R.string.person_emergency_phone), person.emergencyPhone, last = true)
            }
        }

        val unknown = "—"
        Text(
            stringResource(
                R.string.person_created,
                formatter.format(person.createdAt.toLocalDate()),
                person.createdBy?.let(employeeNames::get) ?: unknown,
            ) + " · " + stringResource(
                R.string.person_edited,
                formatter.format(person.updatedAt.toLocalDate()),
                person.updatedBy?.let(employeeNames::get) ?: unknown,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The person's pinned remark, shown above the tabs so it is seen from every tab. */
@Composable
private fun PinnedRemark(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Icon(
                Icons.Filled.PushPin,
                contentDescription = stringResource(R.string.person_pinned_remark),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(end = 10.dp),
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) { content() }
    }
}

/** Label on the left, value on the right; blank optional values show a dash. */
@Composable
private fun InfoRow(label: String, value: String?, last: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.4f),
        )
        Text(
            value?.takeIf { it.isNotBlank() } ?: "—",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.6f),
        )
    }
    if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

