package app.folia.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.BusinessProfile
import app.folia.core.model.Person
import app.folia.core.model.matches
import app.folia.core.security.AccessPolicy
import app.folia.core.security.Permission
import app.folia.core.session.LockReason
import app.folia.core.session.Session
import app.folia.core.session.SessionManager
import app.folia.data.repository.BusinessProfileRepository
import app.folia.data.repository.SessionRepository
import app.folia.data.repository.PersonRepository
import app.folia.ui.common.EmployeeAvatar
import app.folia.ui.people.PersonAvatar
import app.folia.ui.people.personSummary
import app.folia.ui.people.relativeDay
import app.folia.ui.theme.LocalTerms
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** [total] = everyone; [shown] = those matching the search. */
data class PeopleList(val total: Int, val shown: List<Person>, val sessionCounts: Map<Long, Int> = emptyMap())

/** A just-deleted person, offered for undo. */
data class DeletedPerson(val id: Long, val name: String)

@HiltViewModel
class HomeViewModel @Inject constructor(
    profiles: BusinessProfileRepository,
    private val people: PersonRepository,
    sessions: SessionRepository,
    private val session: SessionManager,
    private val policy: AccessPolicy,
) : ViewModel() {
    val profile: StateFlow<BusinessProfile> = profiles.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BusinessProfile())
    val current: StateFlow<Session?> = session.current

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    /** Null until the first load. Search runs in memory (accent- and case-insensitive). */
    val list: StateFlow<PeopleList?> = combine(people.observeAll(), _query, sessions.observeCounts()) { all, q, counts ->
        PeopleList(total = all.size, shown = all.filter { it.matches(q) }, sessionCounts = counts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _deleted = Channel<DeletedPerson>(Channel.BUFFERED)
    val deleted: Flow<DeletedPerson> = _deleted.receiveAsFlow()

    fun setQuery(q: String) { _query.value = q }

    fun lock() = session.lock(LockReason.MANUAL)

    fun canCreate(): Boolean = policy.can(session.currentEmployee, Permission.CREATE_RECORDS)

    /** Called when returning from a profile that was just deleted. */
    fun announceDeleted(id: Long) {
        viewModelScope.launch { people.get(id)?.let { _deleted.send(DeletedPerson(id, it.fullName)) } }
    }

    fun undoDelete(id: Long) {
        viewModelScope.launch { people.restore(id) }
    }
}

/** Home = the people list: search, rows, "New …" button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onEmployees: () -> Unit,
    onSettings: () -> Unit,
    onNewPerson: () -> Unit,
    onOpenPerson: (Long) -> Unit,
    deletedPersonId: Long?,
    onDeletedPersonHandled: () -> Unit,
    vm: HomeViewModel = hiltViewModel(),
) {
    val profile by vm.profile.collectAsStateWithLifecycle()
    val session by vm.current.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val list by vm.list.collectAsStateWithLifecycle()
    val employee = session?.employee ?: return
    val terms = LocalTerms.current
    val newLabel = stringResource(R.string.people_new, terms.personOne.lowercase())
    var menuOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val undoLabel = stringResource(R.string.action_undo)

    // Hand the deleted id to the ViewModel once; the snackbar is driven from its channel so
    // clearing the id doesn't cancel it.
    LaunchedEffect(deletedPersonId) {
        deletedPersonId?.let { vm.announceDeleted(it); onDeletedPersonHandled() }
    }
    LaunchedEffect(Unit) {
        vm.deleted.collect { d ->
            val result = snackbar.showSnackbar(
                message = context.getString(R.string.people_deleted, d.name),
                actionLabel = undoLabel,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) vm.undoDelete(d.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        if (profile.name.isNotBlank()) {
                            Text(
                                profile.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(terms.personMany, maxLines = 1)
                    }
                },
                actions = {
                    // Current employee + lock: one tap returns to the picker.
                    TextButton(onClick = vm::lock) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            EmployeeAvatar(employee, size = 32.dp)
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = stringResource(R.string.home_lock, employee.name),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.home_menu))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_employees)) },
                            onClick = { menuOpen = false; onEmployees() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.home_settings)) },
                            onClick = { menuOpen = false; onSettings() },
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (vm.canCreate()) {
                ExtendedFloatingActionButton(
                    onClick = onNewPerson,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(newLabel) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val current = list ?: return@Scaffold
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (current.total > 0) {
                SearchField(query, vm::setQuery, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            when {
                current.total == 0 -> Message(
                    title = stringResource(R.string.home_empty, terms.personMany.lowercase()),
                    body = stringResource(R.string.people_empty_body, newLabel),
                )
                current.shown.isEmpty() -> Message(
                    title = stringResource(R.string.people_no_results, query.trim()),
                    body = null,
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 340.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(current.shown, key = { it.id }) { person ->
                        PersonRow(person, current.sessionCounts[person.id] ?: 0) { onOpenPerson(person.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text(stringResource(R.string.people_search)) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) {
                    Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.people_search_clear))
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        ),
        // Hide the keyboard but keep focus (clearing focus lets a hardware Enter "click"
        // whatever gets focus next).
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = modifier.fillMaxWidth().widthIn(max = 720.dp),
    )
}

@Composable
private fun PersonRow(person: Person, sessionCount: Int, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardDefaults.shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
            PersonAvatar(person, size = 44.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    person.fullName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    personSummary(person),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.people_updated, relativeDay(person.updatedAt)) +
                        " · " + pluralStringResource(R.plurals.session_count, sessionCount, sessionCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Message(title: String, body: String?) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.fillMaxSize().padding(24.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (body != null) {
            Text(
                body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
