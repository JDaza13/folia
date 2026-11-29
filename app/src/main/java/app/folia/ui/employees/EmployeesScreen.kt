package app.folia.ui.employees

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.Employee
import app.folia.core.security.AccessPolicy
import app.folia.core.security.Permission
import app.folia.core.session.SessionManager
import app.folia.data.photos.PhotoStore
import app.folia.data.repository.EmployeeRepository
import app.folia.ui.common.EmployeeAvatar
import app.folia.ui.common.SectionHeader
import app.folia.ui.photos.AvatarEditor
import app.folia.ui.theme.AvatarPalette
import app.folia.ui.theme.avatarPalette
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the editor sheet is showing: a new employee (id = null) or an existing one. */
data class EmployeeDraft(
    val id: Long? = null,
    val name: String = "",
    val role: String = "",
    val colorIndex: Int = 0,
    val active: Boolean = true,
    val photoFile: String? = null,
)

@HiltViewModel
class EmployeesViewModel @Inject constructor(
    private val repo: EmployeeRepository,
    private val policy: AccessPolicy,
    private val session: SessionManager,
    private val photos: PhotoStore,
) : ViewModel() {

    /** Photos encrypted while the sheet was open; unused ones are discarded. */
    private val unsavedPhotos = mutableSetOf<String>()

    fun photoStored(fileName: String) { unsavedPhotos += fileName }

    /** Sheet closed without saving. */
    fun cancel() {
        unsavedPhotos.forEach(photos::discard)
        unsavedPhotos.clear()
    }

    val employees: StateFlow<List<Employee>?> = repo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val messages: SharedFlow<Int> = _messages.asSharedFlow()

    private fun canManage() = policy.can(session.currentEmployee, Permission.MANAGE_EMPLOYEES)

    fun newDraft(): EmployeeDraft? {
        if (!canManage()) { _messages.tryEmit(R.string.employees_no_permission); return null }
        // Next unused-looking color, so new people don't all look the same.
        val next = (employees.value?.size ?: 0) % AvatarPalette.size
        return EmployeeDraft(colorIndex = next)
    }

    fun editDraft(employee: Employee): EmployeeDraft? {
        if (!canManage()) { _messages.tryEmit(R.string.employees_no_permission); return null }
        return EmployeeDraft(employee.id, employee.name, employee.role, employee.colorIndex, employee.active, employee.photoFile)
    }

    fun save(draft: EmployeeDraft) {
        if (draft.name.isBlank() || !canManage()) return
        unsavedPhotos.filter { it != draft.photoFile }.forEach(photos::discard)
        unsavedPhotos.clear()
        viewModelScope.launch {
            if (draft.id == null) {
                repo.create(draft.name, draft.role, draft.colorIndex, draft.photoFile)
            } else {
                repo.update(draft.id, draft.name, draft.role, draft.colorIndex, draft.active, draft.photoFile)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeesScreen(onBack: () -> Unit, vm: EmployeesViewModel = hiltViewModel()) {
    val employees by vm.employees.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf<EmployeeDraft?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val messageText = stringResource(R.string.employees_no_permission)

    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(messageText) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.employees_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { draft = vm.newDraft() },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.employees_add)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = employees.orEmpty()
        val (active, inactive) = list.partition { it.active }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            items(active, key = { it.id }) { e -> EmployeeRow(e) { draft = vm.editDraft(e) } }
            if (inactive.isNotEmpty()) {
                item {
                    SectionHeader(
                        stringResource(R.string.employees_inactive_header),
                        Modifier.padding(start = 8.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                items(inactive, key = { it.id }) { e -> EmployeeRow(e) { draft = vm.editDraft(e) } }
            }
        }
    }

    draft?.let { current ->
        ModalBottomSheet(
            onDismissRequest = { vm.cancel(); draft = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            EmployeeEditor(
                initial = current,
                onSave = { vm.save(it); draft = null },
                onPhotoStored = vm::photoStored,
            )
        }
    }
}

@Composable
private fun EmployeeRow(employee: Employee, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (employee.active) MaterialTheme.colorScheme.surfaceContainerLowest
            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardDefaults.shape)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(12.dp)) {
            EmployeeAvatar(employee, size = 44.dp)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(employee.name, style = MaterialTheme.typography.titleMedium)
                val subtitle = if (employee.active) employee.role
                else listOf(employee.role, stringResource(R.string.employees_inactive_hint)).filter { it.isNotBlank() }.joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmployeeEditor(initial: EmployeeDraft, onSave: (EmployeeDraft) -> Unit, onPhotoStored: (String) -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var role by remember { mutableStateOf(initial.role) }
    var color by remember { mutableIntStateOf(initial.colorIndex) }
    var active by remember { mutableStateOf(initial.active) }
    var photo by remember { mutableStateOf(initial.photoFile) }
    var triedSave by remember { mutableStateOf(false) }
    val nameMissing = name.isBlank()

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 20.dp),
    ) {
        Text(
            stringResource(if (initial.id == null) R.string.employees_add else R.string.employees_edit),
            style = MaterialTheme.typography.titleLarge,
        )
        AvatarEditor(
            photoFile = photo,
            initials = Employee(0, name, "", color, true).initials,
            colorIndex = color,
            onChange = { stored -> stored?.let { onPhotoStored(it.fileName) }; photo = stored?.fileName },
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.employees_name)) },
            isError = triedSave && nameMissing,
            supportingText = { if (triedSave && nameMissing) Text(stringResource(R.string.employees_name_required)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = role,
            onValueChange = { role = it },
            label = { Text(stringResource(R.string.employees_role)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.employees_color))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                avatarPalette().forEachIndexed { index, (bg, fg) ->
                    val selected = index == color
                    val label = stringResource(R.string.employees_color_option, index + 1)
                    Surface(
                        shape = CircleShape,
                        color = bg,
                        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .selectable(selected = selected, role = Role.RadioButton) { color = index }
                            .semantics { contentDescription = label },
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = fg,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }

        if (initial.id != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.employees_active), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(if (active) R.string.employees_active_hint else R.string.employees_inactive_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = active, onCheckedChange = { active = it })
            }
        }

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = {
                triedSave = true
                if (!nameMissing) onSave(initial.copy(name = name, role = role, colorIndex = color, active = active, photoFile = photo))
            },
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.action_save)) }
    }
}
