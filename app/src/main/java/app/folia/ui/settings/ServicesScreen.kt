package app.folia.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.folia.R
import app.folia.core.model.Service
import app.folia.core.security.AccessPolicy
import app.folia.core.security.Permission
import app.folia.core.session.SessionManager
import app.folia.data.repository.ServiceRepository
import app.folia.ui.common.SectionHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ServicesViewModel @Inject constructor(
    private val repo: ServiceRepository,
    signIn: SessionManager,
    policy: AccessPolicy,
) : ViewModel() {
    val services: StateFlow<List<Service>?> = repo.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val canManage: Boolean = policy.can(signIn.currentEmployee, Permission.MANAGE_SETTINGS)

    var newName by mutableStateOf(""); private set
    var duplicate by mutableStateOf(false); private set

    fun onNewNameChange(v: String) { newName = v; duplicate = false }

    fun add() {
        if (!canManage || newName.isBlank()) return
        viewModelScope.launch {
            if (repo.add(newName)) newName = "" else duplicate = true
        }
    }

    /** Calls [done] with false when the name is taken. */
    fun rename(service: Service, name: String, done: (Boolean) -> Unit) {
        if (!canManage) return
        viewModelScope.launch { done(repo.rename(service.id, name)) }
    }

    fun setActive(service: Service, active: Boolean) {
        if (canManage) viewModelScope.launch { repo.setActive(service.id, active) }
    }

    fun move(service: Service, delta: Int) {
        if (canManage) viewModelScope.launch { repo.move(service.id, delta) }
    }
}

/** The business's service catalog: add, rename, reorder, deactivate (never delete). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen(onBack: () -> Unit, vm: ServicesViewModel = hiltViewModel()) {
    val all by vm.services.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<Service?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.services_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        val list = all ?: return@Scaffold
        val active = list.filter { it.active }
        val inactive = list.filterNot { it.active }
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            ) {
                item {
                    Text(
                        stringResource(R.string.services_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                if (vm.canManage) {
                    item {
                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = vm.newName,
                                onValueChange = vm::onNewNameChange,
                                label = { Text(stringResource(R.string.services_new)) },
                                isError = vm.duplicate,
                                supportingText = if (vm.duplicate) {
                                    { Text(stringResource(R.string.services_duplicate)) }
                                } else null,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { vm.add() }),
                                modifier = Modifier.weight(1f),
                            )
                            Button(onClick = vm::add, enabled = vm.newName.isNotBlank(), modifier = Modifier.padding(top = 8.dp).height(48.dp)) {
                                Text(stringResource(R.string.action_add))
                            }
                        }
                    }
                }
                if (active.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.services_empty),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    }
                }
                items(active, key = { it.id }) { s ->
                    val index = active.indexOf(s)
                    ServiceRow(
                        service = s,
                        canManage = vm.canManage,
                        canMoveUp = index > 0,
                        canMoveDown = index < active.lastIndex,
                        onMove = { vm.move(s, it) },
                        onRename = { renaming = s },
                        onToggleActive = { vm.setActive(s, false) },
                    )
                }
                if (inactive.isNotEmpty()) {
                    item {
                        Box(Modifier.padding(top = 20.dp, bottom = 4.dp)) { SectionHeader(stringResource(R.string.services_inactive)) }
                        Text(
                            stringResource(R.string.services_deactivate_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(inactive, key = { it.id }) { s ->
                        ServiceRow(
                            service = s,
                            canManage = vm.canManage,
                            canMoveUp = false,
                            canMoveDown = false,
                            onMove = {},
                            onRename = { renaming = s },
                            onToggleActive = { vm.setActive(s, true) },
                        )
                    }
                }
            }
        }
    }

    renaming?.let { s ->
        RenameDialog(
            initial = s.name,
            onDismiss = { renaming = null },
            onRename = { name, showDuplicate -> vm.rename(s, name) { ok -> if (ok) renaming = null else showDuplicate() } },
        )
    }
}

@Composable
private fun ServiceRow(
    service: Service,
    canManage: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
    onRename: () -> Unit,
    onToggleActive: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = {
            Text(
                service.name,
                color = if (service.active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = if (!canManage) null else {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (service.active) {
                        IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.services_move_up))
                        }
                        IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.services_move_down))
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.home_menu))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.services_rename)) }, onClick = { menu = false; onRename() })
                                DropdownMenuItem(text = { Text(stringResource(R.string.services_deactivate)) }, onClick = { menu = false; onToggleActive() })
                            }
                        }
                    } else {
                        TextButton(onClick = onToggleActive) { Text(stringResource(R.string.services_reactivate)) }
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        modifier = Modifier.fillMaxWidth().let { if (canManage) it.clickable(onClick = onRename) else it },
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun RenameDialog(initial: String, onDismiss: () -> Unit, onRename: (String, showDuplicate: () -> Unit) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    var duplicate by rememberSaveable { mutableStateOf(false) }
    val submit = { if (name.isNotBlank()) onRename(name) { duplicate = true } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.services_rename)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; duplicate = false },
                isError = duplicate,
                supportingText = if (duplicate) {
                    { Text(stringResource(R.string.services_duplicate)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
        },
        confirmButton = { TextButton(onClick = submit, enabled = name.isNotBlank()) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
